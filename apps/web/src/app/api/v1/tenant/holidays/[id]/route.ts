import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"

const patchSchema = z.object({ name: z.string().min(1).max(60).optional(), date: z.string().optional(), type: z.enum(["PUBLIC", "OPTIONAL", "COMPANY"]).optional() })

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "leave:manage")
  const { id } = await params
  const body = await parseBody(req, patchSchema)
  const holiday = await db.holiday.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!holiday) throw new ApiError(404, "Holiday not found")
  await db.holiday.update({ where: { id }, data: body })
  await auditTenant(ctx.tenant.id, ctx.user, "holiday.updated", { entityType: "Holiday", entityId: id })
  return ok({ ok: true })
})

export const DELETE = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "leave:manage")
  const { id } = await params
  const holiday = await db.holiday.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!holiday) throw new ApiError(404, "Holiday not found")
  await db.holiday.delete({ where: { id } })
  await auditTenant(ctx.tenant.id, ctx.user, "holiday.deleted", { entityType: "Holiday", entityId: id })
  return ok({ ok: true })
})
