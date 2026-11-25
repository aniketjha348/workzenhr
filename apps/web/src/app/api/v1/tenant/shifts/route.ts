import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, assertPlanModule } from "@/lib/server/api"

const schema = z.object({ name: z.string().min(1).max(50), startTime: z.string(), endTime: z.string(), breakMinutes: z.number().int().min(0).max(240), graceMinutes: z.number().int().min(0).max(60) })

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "org:read")
  await assertPlanModule(ctx, "attendancePro")
  const shifts = await db.shift.findMany({ where: { tenantId: ctx.tenant.id }, orderBy: { createdAt: "asc" } })
  return ok({ shifts })
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "org:manage")
  await assertPlanModule(ctx, "attendancePro")
  const body = await parseBody(req, schema)
  const dupe = await db.shift.findFirst({ where: { tenantId: ctx.tenant.id, name: body.name } })
  if (dupe) throw new ApiError(409, "A shift with this name already exists")
  const shift = await db.shift.create({ data: { tenantId: ctx.tenant.id, ...body } })
  await auditTenant(ctx.tenant.id, ctx.user, "shift.created", { entityType: "Shift", entityId: shift.id })
  return ok({ ok: true, shift }, 201)
})
