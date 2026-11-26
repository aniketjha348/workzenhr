import { readJson } from "@/lib/server/json"
import { platformDb as db } from "@/lib/db"
import { ok, requirePlatform, route, pageParams } from "@/lib/server/api"

export const GET = route(async (req) => {
  await requirePlatform(req)
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url, 30)
  const q = url.searchParams.get("q") || ""
  const action = url.searchParams.get("action") || ""
  const where = {
    AND: [
      q ? { OR: [{ actorEmail: { contains: q } }, { action: { contains: q } }, { tenantSlug: { contains: q } }] } : {},
      action ? { action } : {},
    ],
  }
  const [total, logs] = await Promise.all([
    db.platformAuditLog.count({ where }),
    db.platformAuditLog.findMany({ where, orderBy: { createdAt: "desc" }, skip, take }),
  ])
  return ok({
    total, page, pageSize,
    logs: logs.map((l) => ({ ...l, meta: readJson<Record<string, unknown> | null>(l.meta, null) })),
  })
})
