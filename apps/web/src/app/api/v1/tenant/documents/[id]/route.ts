import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"
import { createReadStream, existsSync, statSync } from "fs"
import { join, resolve } from "path"
import { Readable } from "stream"

const STORAGE_ROOT = join(process.cwd(), "db", "storage")

function canAccess(doc: { accessLevel: string; employeeId: string | null }, role: string, employeeId: string | null): boolean {
  if (role === "OWNER" || role === "HR_ADMIN") return true
  if (role === "HR_MANAGER" || role === "PAYROLL_ADMIN") return doc.accessLevel !== "ADMIN_ONLY"
  if (role === "DEPT_MANAGER" || role === "TEAM_LEAD") return ["MANAGER", "SELF"].includes(doc.accessLevel)
  if (role === "EMPLOYEE" || role === "RECRUITER") {
    return doc.accessLevel === "SELF" && doc.employeeId !== null && doc.employeeId === employeeId
  }
  return false
}

// secure download — permission checked, streamed from tenant storage dir
export const GET = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "documents:read")
  const { id } = await params
  const tid = ctx.tenant.id
  const doc = await db.documentFile.findFirst({ where: { id, tenantId: tid } })
  if (!doc) throw new ApiError(404, "Document not found")
  if (!canAccess(doc, ctx.user.role, ctx.user.employeeId)) throw new ApiError(403, "You do not have access to this document", "NO_PERMISSION")
  if (!doc.fileName) throw new ApiError(404, "No file attached to this document record")

  // Strict anti-path-traversal check
  const tenantDir = resolve(STORAGE_ROOT, tid)
  const fullFilePath = resolve(tenantDir, doc.fileName)
  if (!fullFilePath.startsWith(tenantDir)) {
    throw new ApiError(403, "Access denied: directory traversal attempt blocked", "FORBIDDEN")
  }
  if (!existsSync(fullFilePath)) throw new ApiError(404, "Stored file is missing")

  const stat = statSync(fullFilePath)
  const stream = Readable.toWeb(createReadStream(fullFilePath)) as ReadableStream
  return new Response(stream, {
    headers: {
      "Content-Type": doc.mimeType || "application/octet-stream",
      "Content-Length": String(stat.size),
      "Content-Disposition": `attachment; filename="${doc.name.replace(/"/g, "")}${doc.mimeType === "text/plain" ? ".txt" : ""}"`,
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
  const body = await parseBody(req, patchSchema)
  await db.documentFile.update({ where: { id }, data: body })
  await auditTenant(ctx.tenant.id, ctx.user, "document.updated", { entityType: "DocumentFile", entityId: id })
  return ok({ ok: true })
})

export const DELETE = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "documents:manage")
  const { id } = await params
  const doc = await db.documentFile.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!doc) throw new ApiError(404, "Document not found")
  await db.documentFile.delete({ where: { id } })
  await auditTenant(ctx.tenant.id, ctx.user, "document.deleted", { entityType: "DocumentFile", entityId: id })
  return ok({ ok: true, message: "Document deleted." })
})
