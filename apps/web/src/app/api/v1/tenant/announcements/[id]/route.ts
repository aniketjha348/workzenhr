import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"

const patchSchema = z.object({
  title: z.string().min(2).max(120).optional(),
  body: z.string().min(2).max(4000).optional(),
  priority: z.enum(["NORMAL", "HIGH", "URGENT"]).optional(),
  publish: z.boolean().optional(),
})

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "announcements:manage")
  const { id } = await params
  const ann = await db.announcement.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!ann) throw new ApiError(404, "Announcement not found")
  const body = await parseBody(req, patchSchema)
  await db.announcement.update({
    where: { id },
    data: { ...body, ...(body.publish && !ann.publishedAt ? { publishedAt: new Date() } : {}) },
  })
  await auditTenant(ctx.tenant.id, ctx.user, "announcement.updated", { entityType: "Announcement", entityId: id })
  return ok({ ok: true })
})

export const DELETE = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "announcements:manage")
  const { id } = await params
  const ann = await db.announcement.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!ann) throw new ApiError(404, "Announcement not found")
  await db.announcement.delete({ where: { id } })
  await auditTenant(ctx.tenant.id, ctx.user, "announcement.deleted", { entityType: "Announcement", entityId: id })
  return ok({ ok: true })
})
