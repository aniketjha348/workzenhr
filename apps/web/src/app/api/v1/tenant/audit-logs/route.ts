import { readJson } from "@/lib/server/json"
import { db } from "@/lib/db"
import { ok, requireTenant, route, pageParams } from "@/lib/server/api"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "audit:read")
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url, 30)
  const q = url.searchParams.get("q") || ""
  const where = { tenantId: ctx.tenant.id, ...(q ? { OR: [{ actorEmail: { contains: q } }, { action: { contains: q } }] } : {}) }
  const [total, logs] = await Promise.all([
    db.tenantAuditLog.count({ where }),
    db.tenantAuditLog.findMany({ where, orderBy: { createdAt: "desc" }, skip, take }),
  ])
  return ok({
    total, page, pageSize,
    logs: logs.map((l) => ({ ...l, meta: readJson<Record<string, unknown> | null>(l.meta, null) })),
  })
})
