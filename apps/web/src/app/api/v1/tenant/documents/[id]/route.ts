import { extname } from "node:path"
import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"
import { deleteDocument, getDocument } from "@/lib/server/storage"
import { canAccessDocument, canManageAdminOnlyDocuments } from "@/lib/server/document-policy"

const MIME_EXT: Record<string, string> = {
  "application/pdf": ".pdf",
  "text/plain": ".txt",
  "image/png": ".png",
  "image/jpeg": ".jpg",
  "application/msword": ".doc",
  "application/vnd.openxmlformats-officedocument.wordprocessingml.document": ".docx",
}

function downloadFilename(doc: { name: string; mimeType: string | null; fileName: string | null }): string {
  const base = doc.name.replace(/["\r\n]/g, "") || "document"
  const ext = (doc.mimeType && MIME_EXT[doc.mimeType]) || (doc.fileName ? extname(doc.fileName) : "")
  if (!ext || base.toLowerCase().endsWith(ext.toLowerCase())) return base
  return `${base}${ext}`
}

// secure download — permission checked, streamed from tenant storage dir
export const GET = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "documents:read")
  const { id } = await params
  const tid = ctx.tenant.id
  const doc = await db.documentFile.findFirst({ where: { id, tenantId: tid } })
  if (!doc) throw new ApiError(404, "Document not found")
  if (!(await canAccessDocument(ctx, doc))) throw new ApiError(403, "You do not have access to this document", "NO_PERMISSION")
  if (!doc.fileName) throw new ApiError(404, "No file attached to this document record")

  let data: Buffer
  try {
    data = await getDocument(doc.fileName, tid)
  } catch {
    throw new ApiError(404, "Stored file is missing")
  }
  return new Response(new Uint8Array(data), {
    headers: {
      "Content-Type": doc.mimeType || "application/octet-stream",
      "Content-Length": String(data.byteLength),
      "Content-Disposition": `attachment; filename="${downloadFilename(doc)}"`,
      "X-Content-Type-Options": "nosniff",
    },
  })
})

const patchSchema = z.object({
  name: z.string().min(1).max(120).optional(),
  accessLevel: z.enum(["ADMIN_ONLY", "HR", "MANAGER", "SELF"]).optional(),
  expiresOn: z.string().nullable().optional(),
  issuedOn: z.string().nullable().optional(),
})

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "documents:manage")
  const { id } = await params
  const doc = await db.documentFile.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!doc) throw new ApiError(404, "Document not found")
  // Same policy as download: metadata edits/deletes require access.
  if (!(await canAccessDocument(ctx, doc))) throw new ApiError(403, "You do not have access to this document", "NO_PERMISSION")
  const body = await parseBody(req, patchSchema)
  if (body.accessLevel === "ADMIN_ONLY" && !canManageAdminOnlyDocuments(ctx)) {
    throw new ApiError(403, "Only an Owner or HR Admin can mark documents admin-only", "NO_PERMISSION")
  }
  await db.documentFile.update({ where: { id }, data: body })
  await auditTenant(ctx.tenant.id, ctx.user, "document.updated", { entityType: "DocumentFile", entityId: id })
  return ok({ ok: true })
})

export const DELETE = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "documents:manage")
  const { id } = await params
  const doc = await db.documentFile.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!doc) throw new ApiError(404, "Document not found")
  if (!(await canAccessDocument(ctx, doc))) throw new ApiError(403, "You do not have access to this document", "NO_PERMISSION")
  await db.documentFile.delete({ where: { id } })
  if (doc.fileName) await deleteDocument(doc.fileName, ctx.tenant.id).catch((error) => console.error("[documents] Failed to delete stored object", error))
  await auditTenant(ctx.tenant.id, ctx.user, "document.deleted", { entityType: "DocumentFile", entityId: id })
  return ok({ ok: true, message: "Document deleted." })
})
