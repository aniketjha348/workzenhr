import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, enumParam } from "@/lib/server/api"
import { randomBytes } from "crypto"
import { deleteDocument, putDocument } from "@/lib/server/storage"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "documents:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const category = enumParam(url.searchParams.get("category"), ["OFFER_LETTER", "CONTRACT", "ID_PROOF", "CERTIFICATE", "POLICY", "OTHER"] as const, "category")
  const isEmployeeOnly = ctx.user.role === "EMPLOYEE"
  const isHROrAdmin = ["OWNER", "HR_ADMIN", "HR_MANAGER"].includes(ctx.user.role)

  // access rules: ADMIN_ONLY → owner/hr admin only; SELF → employee sees own + policies
  const where = {
    tenantId: tid,
    ...(category ? { category } : {}),
    ...(isEmployeeOnly
      ? { OR: [{ employeeId: ctx.user.employeeId, accessLevel: "SELF" as const }, { employeeId: null, accessLevel: "SELF" as const }] }
      : !isHROrAdmin
        ? { accessLevel: { in: ["HR", "MANAGER", "SELF"] as ("HR" | "MANAGER" | "SELF")[] } }
        : {}),
  }
  const documents = await db.documentFile.findMany({
    where,
    orderBy: { createdAt: "desc" },
  })
  const employees = isEmployeeOnly ? [] : await db.employee.findMany({ where: { tenantId: tid, deletedAt: null }, select: { id: true, firstName: true, lastName: true, employeeCode: true } })
  const employeeById = new Map(employees.map((e) => [e.id, e]))
  const docsWithEmployee = documents.map((d) => ({
    ...d,
    employee: d.employeeId ? employeeById.get(d.employeeId) ?? null : null,
  }))
  const expiringSoon = documents.filter((d) => d.expiresOn && new Date(d.expiresOn).getTime() - Date.now() < 30 * 86400000 && new Date(d.expiresOn).getTime() > Date.now())
  return ok({ documents: docsWithEmployee, employees, expiringSoon: expiringSoon.map((d) => ({ id: d.id, name: d.name, expiresOn: d.expiresOn })) })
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
