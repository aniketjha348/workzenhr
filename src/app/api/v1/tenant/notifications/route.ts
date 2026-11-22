import { z } from "zod"
import { db } from "@/lib/db"
import { ok, requireTenant, route, parseBody } from "@/lib/server/api"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req)
  const tid = ctx.tenant.id
  const notifications = await db.notificationMsg.findMany({
    where: { tenantId: tid, tenantUserId: ctx.user.id },
    orderBy: { createdAt: "desc" },
    take: 30,
  })
  const unread = notifications.filter((n) => !n.readAt).length
  return ok({ notifications, unread })
})

const schema = z.object({ ids: z.array(z.string()).optional(), all: z.boolean().default(false) })

export const PATCH = route(async (req) => {
  const ctx = await requireTenant(req)
  const tid = ctx.tenant.id
  const body = await parseBody(req, schema)
  await db.notificationMsg.updateMany({
    where: { tenantId: tid, tenantUserId: ctx.user.id, readAt: null, ...(body.all ? {} : { id: { in: body.ids || [] } }) },
    data: { readAt: new Date() },
  })
  return ok({ ok: true })
})
