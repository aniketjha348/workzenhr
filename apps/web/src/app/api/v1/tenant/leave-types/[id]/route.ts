import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"

const patchSchema = z.object({ name: z.string().min(1).max(60).optional(), annualDays: z.number().int().min(0).max(365).optional(), paid: z.boolean().optional(), requiresApproval: z.boolean().optional(), carryForwardCap: z.number().min(0).max(365).optional() })

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "leave:manage")
  const { id } = await params
  const body = await parseBody(req, patchSchema)
  const lt = await db.leaveType.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!lt) throw new ApiError(404, "Leave type not found")
  await db.leaveType.update({ where: { id }, data: body })
  await auditTenant(ctx.tenant.id, ctx.user, "leave_type.updated", { entityType: "LeaveType", entityId: id })
  return ok({ ok: true })
})

export const DELETE = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "leave:manage")
  const { id } = await params
  const lt = await db.leaveType.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!lt) throw new ApiError(404, "Leave type not found")
  const inUse = await db.leaveRequest.count({ where: { tenantId: ctx.tenant.id, leaveTypeId: id } })
  if (inUse > 0) throw new ApiError(409, `${inUse} leave request(s) reference this type — it cannot be deleted`)
  await db.leaveType.delete({ where: { id } })
  await auditTenant(ctx.tenant.id, ctx.user, "leave_type.deleted", { entityType: "LeaveType", entityId: id })
  return ok({ ok: true })
})
