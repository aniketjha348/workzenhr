import type { Prisma } from "@prisma/client"
import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, enumParam, pageParams } from "@/lib/server/api"
import { randomBytes } from "crypto"
import { deleteDocument, putDocument } from "@/lib/server/storage"
import { canManageAdminOnlyDocuments, documentVisibilityWhere } from "@/lib/server/document-policy"
import { localNow, addDaysISO } from "@/lib/time-ist"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "documents:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const category = enumParam(url.searchParams.get("category"), ["OFFER_LETTER", "CONTRACT", "ID_PROOF", "CERTIFICATE", "POLICY", "OTHER"] as const, "category")
  const isEmployeeOnly = ctx.user.role === "EMPLOYEE"
  const { page, pageSize, skip, take } = pageParams(url, 20)
  const q = (url.searchParams.get("q") || "").trim().slice(0, 80)

  // DocumentFile has no relation to Employee, so resolve name/code matches to
  // ids first (bounded) and include them in the search predicate.
  const employeeMatches = q && !isEmployeeOnly
    ? await db.employee.findMany({
        where: {
          tenantId: tid, deletedAt: null,
          OR: [{ firstName: { contains: q } }, { lastName: { contains: q } }, { employeeCode: { contains: q } }],
        },
        select: { id: true },
        take: 100,
      })
    : []
  const searchOR = q
    ? [
        { name: { contains: q } },
        { uploadedBy: { contains: q } },
        ...(employeeMatches.length ? [{ employeeId: { in: employeeMatches.map((e) => e.id) } }] : []),
      ]
    : null

  // One policy for list, download, PATCH and DELETE (document-policy.ts).
  const visibility = await documentVisibilityWhere(ctx)
  // Visibility is expressed as OR groups, so a search OR must be AND-ed with it.
  // Spreading both into one object silently dropped access control whenever a
  // query string was present (the later OR key won).
  const where: Prisma.DocumentFileWhereInput = {
    AND: [
      visibility,
      ...(category ? [{ category }] : []),
      ...(searchOR ? [{ OR: searchOR }] : []),
    ],
  }
  // Business dates must be the workspace's dates. Using the server UTC date here
  // made expiring-document windows a day off for IST between 00:00 and 05:29.
  const today = localNow(ctx.tenant.timezone).date
  const inThirtyDays = addDaysISO(today, 30)
  const [total, documents, expiring] = await Promise.all([
    db.documentFile.count({ where }),
    // One page at a time — the vault must never stream an unbounded archive.
    db.documentFile.findMany({ where, orderBy: { createdAt: "desc" }, skip, take }),
    db.documentFile.findMany({
      where: { ...visibility, expiresOn: { gte: today, lte: inThirtyDays } },
      orderBy: { expiresOn: "asc" },
      take: 20,
      select: { id: true, name: true, expiresOn: true },
    }),
  ])
  // Resolve only the employees actually referenced by visible documents — the
  // old response shipped the entire roster (and DocumentFile has no relation
  // to join through). Identity fields only.
  const referencedIds = [...new Set(documents.map((d) => d.employeeId).filter((id): id is string => Boolean(id)))]
  const employees = isEmployeeOnly || referencedIds.length === 0
    ? []
    : await db.employee.findMany({
        where: { tenantId: tid, id: { in: referencedIds } },
        select: { id: true, firstName: true, lastName: true, employeeCode: true },
      })
  const employeeById = new Map(employees.map((e) => [e.id, e]))
  const docsWithEmployee = documents.map((d) => ({
    ...d,
    employee: d.employeeId ? employeeById.get(d.employeeId) ?? null : null,
  }))
  return ok({
    documents: docsWithEmployee,
    expiringSoon: expiring,
    total,
    page,
    pageSize,
  })
})

const MAX_SIZE = 5 * 1024 * 1024
const ALLOWED_MIME = ["application/pdf", "text/plain", "image/png", "image/jpeg", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"]

const createSchema = z.object({
  name: z.string().min(1).max(120),
  category: z.enum(["OFFER_LETTER", "CONTRACT", "ID_PROOF", "CERTIFICATE", "POLICY", "OTHER"]),
  employeeId: z.string().optional().nullable(),
  accessLevel: z.enum(["ADMIN_ONLY", "HR", "MANAGER", "SELF"]).default("HR"),
  issuedOn: z.string().optional().nullable(),
  expiresOn: z.string().optional().nullable(),
})

// multipart upload: metadata fields + optional `file`
export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "documents:manage")
  const tid = ctx.tenant.id
  const contentType = req.headers.get("content-type") || ""
  // Reject oversized uploads before buffering the multipart body.
  const declared = Number(req.headers.get("content-length") || 0)
  if (Number.isFinite(declared) && declared > MAX_SIZE + 1024 * 1024) throw new ApiError(413, "File must be under 5 MB")

  let meta: Record<string, string> = {}
  let file: File | null = null
  if (contentType.includes("multipart/form-data")) {
    const form = await req.formData()
    file = form.get("file") instanceof File ? (form.get("file") as File) : null
    meta = Object.fromEntries([...form.entries()].filter(([k]) => k !== "file").map(([k, v]) => [k, String(v)]))
  } else {
    const body = (await req.json().catch(() => ({}))) as Record<string, unknown>
    meta = Object.fromEntries(Object.entries(body).map(([k, v]) => [k, v == null ? "" : String(v)]))
  }

  const parsed = createSchema.parse({
    name: meta.name, category: meta.category || "OTHER",
    employeeId: meta.employeeId || null, accessLevel: meta.accessLevel || "HR",
    issuedOn: meta.issuedOn || null, expiresOn: meta.expiresOn || null,
  })
  if (parsed.accessLevel === "ADMIN_ONLY" && !canManageAdminOnlyDocuments(ctx)) {
    throw new ApiError(403, "Only an Owner or HR Admin can create admin-only documents", "NO_PERMISSION")
  }
  if (parsed.employeeId) {
    const emp = await db.employee.findFirst({ where: { id: parsed.employeeId, tenantId: tid, deletedAt: null } })
    if (!emp) throw new ApiError(422, "Invalid employee for document link")
  }

  let fileName: string | null = null, mimeType: string | null = null, sizeBytes: number | null = null
  if (file && file.size > 0) {
    if (file.size > MAX_SIZE) throw new ApiError(413, "File must be under 5 MB")
    if (!ALLOWED_MIME.includes(file.type)) throw new ApiError(415, `Unsupported file type: ${file.type || "unknown"}`)
    fileName = `${tid}/${randomBytes(8).toString("hex")}-${file.name.replace(/[^a-zA-Z0-9._-]/g, "_")}`
    await putDocument(fileName, Buffer.from(await file.arrayBuffer()), file.type)
    mimeType = file.type || "application/octet-stream"
    sizeBytes = file.size
  }

  let doc
  try {
    doc = await db.documentFile.create({
      data: {
        tenantId: tid, employeeId: parsed.employeeId || null,
        name: parsed.name, category: parsed.category,
        fileName, mimeType, sizeBytes,
        issuedOn: parsed.issuedOn || null, expiresOn: parsed.expiresOn || null,
        accessLevel: parsed.accessLevel, uploadedBy: ctx.user.email,
      },
    })
  } catch (error) {
    if (fileName) await deleteDocument(fileName).catch(() => undefined)
    throw error
  }
  await auditTenant(tid, ctx.user, "document.uploaded", { entityType: "DocumentFile", entityId: doc.id, meta: { name: doc.name, hasFile: !!fileName } })
  return ok({ ok: true, document: doc, message: fileName ? `Document uploaded.` : `Document record saved (no file attached).` }, 201)
})
