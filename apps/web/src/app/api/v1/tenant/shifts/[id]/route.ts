import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, assertPlanModule } from "@/lib/server/api"

const patchSchema = z.object({ name: z.string().min(1).max(50).optional(), startTime: z.string().optional(), endTime: z.string().optional(), breakMinutes: z.number().int().min(0).max(240).optional(), graceMinutes: z.number().int().min(0).max(60).optional() })

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "org:manage")
  await assertPlanModule(ctx, "attendancePro")
  const { id } = await params
  const body = await parseBody(req, patchSchema)
  const shift = await db.shift.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!shift) throw new ApiError(404, "Shift not found")
  await db.shift.update({ where: { id }, data: body })
  await auditTenant(ctx.tenant.id, ctx.user, "shift.updated", { entityType: "Shift", entityId: id })
  return ok({ ok: true })
})

export const DELETE = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "org:manage")
  await assertPlanModule(ctx, "attendancePro")
  const { id } = await params
  const shift = await db.shift.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!shift) throw new ApiError(404, "Shift not found")
  await db.shift.delete({ where: { id } })
  await auditTenant(ctx.tenant.id, ctx.user, "shift.deleted", { entityType: "Shift", entityId: id })
  return ok({ ok: true })
})
