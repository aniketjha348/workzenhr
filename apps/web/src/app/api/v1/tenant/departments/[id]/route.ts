import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"

const patchSchema = z.object({ name: z.string().min(1).max(60).optional(), description: z.string().max(200).optional().nullable(), headId: z.string().nullable().optional() })

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "org:manage")
  const { id } = await params
  const body = await parseBody(req, patchSchema)
  const dept = await db.department.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!dept) throw new ApiError(404, "Department not found")
  if (body.headId) {
    const head = await db.employee.findFirst({ where: { id: body.headId, tenantId: ctx.tenant.id, deletedAt: null } })
    if (!head) throw new ApiError(422, "Invalid department head")
  }
  await db.department.update({ where: { id }, data: { ...body } })
  await auditTenant(ctx.tenant.id, ctx.user, "department.updated", { entityType: "Department", entityId: id })
  return ok({ ok: true })
})

export const DELETE = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "org:manage")
  const { id } = await params
  const dept = await db.department.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!dept) throw new ApiError(404, "Department not found")
  const inUse = await db.employee.count({ where: { tenantId: ctx.tenant.id, departmentId: id, deletedAt: null } })
  if (inUse > 0) throw new ApiError(409, `${inUse} employee(s) still belong to this department. Move them first.`)
  await db.department.delete({ where: { id } })
  await auditTenant(ctx.tenant.id, ctx.user, "department.deleted", { entityType: "Department", entityId: id })
  return ok({ ok: true })
})
