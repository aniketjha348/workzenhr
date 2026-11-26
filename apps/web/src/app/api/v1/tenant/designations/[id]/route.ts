import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"

const patchSchema = z.object({ title: z.string().min(1).max(60).optional(), level: z.number().int().min(1).max(15).optional(), departmentId: z.string().nullable().optional() })

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "org:manage")
  const { id } = await params
  const body = await parseBody(req, patchSchema)
  const desig = await db.designation.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!desig) throw new ApiError(404, "Designation not found")
  if (body.departmentId) {
    const dept = await db.department.findFirst({ where: { id: body.departmentId, tenantId: ctx.tenant.id } })
    if (!dept) throw new ApiError(422, "Department not found in this workspace")
  }
  await db.designation.update({ where: { id }, data: body })
  await auditTenant(ctx.tenant.id, ctx.user, "designation.updated", { entityType: "Designation", entityId: id })
  return ok({ ok: true })
})

export const DELETE = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "org:manage")
  const { id } = await params
  const desig = await db.designation.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!desig) throw new ApiError(404, "Designation not found")
  const inUse = await db.employee.count({ where: { tenantId: ctx.tenant.id, designationId: id, deletedAt: null } })
  if (inUse > 0) throw new ApiError(409, `${inUse} employee(s) hold this designation. Reassign them first.`)
  await db.designation.delete({ where: { id } })
  await auditTenant(ctx.tenant.id, ctx.user, "designation.deleted", { entityType: "Designation", entityId: id })
  return ok({ ok: true })
})
