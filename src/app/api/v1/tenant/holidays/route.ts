import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"

const schema = z.object({ name: z.string().min(1).max(60), date: z.string().min(8), type: z.enum(["PUBLIC", "OPTIONAL", "COMPANY"]).default("PUBLIC") })

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "org:read")
  const url = new URL(req.url)
  const year = url.searchParams.get("year") || ""
  const holidays = await db.holiday.findMany({
    where: { tenantId: ctx.tenant.id, ...(year ? { date: { gte: `${year}-01-01`, lte: `${year}-12-31` } } : {}) },
    orderBy: { date: "asc" },
  })
  return ok({ holidays })
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "leave:manage")
  const body = await parseBody(req, schema)
  const dupe = await db.holiday.findFirst({ where: { tenantId: ctx.tenant.id, date: body.date, name: body.name } })
  if (dupe) throw new ApiError(409, "This holiday already exists")
  const holiday = await db.holiday.create({ data: { tenantId: ctx.tenant.id, ...body } })
  await auditTenant(ctx.tenant.id, ctx.user, "holiday.created", { entityType: "Holiday", entityId: holiday.id })
  return ok({ ok: true, holiday }, 201)
})
