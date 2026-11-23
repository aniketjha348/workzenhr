import { platformDb as db } from "@/lib/db"
import { ok, requirePlatform, route } from "@/lib/server/api"

/**
 * Liveness probe (public, unauthenticated) for load balancers / Docker
 * healthchecks: returns only status + uptime. Pass ?detail=1 with a platform
 * session for the full service/metrics breakdown used by Monitoring.
 */
export const GET = route(async (req) => {
  const started = Date.now()
  let dbOk = false, dbLatency = -1
  try {
    await db.$queryRaw`SELECT 1`
    dbOk = true
    dbLatency = Date.now() - started
  } catch { dbOk = false }

  const url = new URL(req.url)
  if (url.searchParams.get("detail") !== "1") {
    return ok(
      { status: dbOk ? "ok" : "degraded", uptimeSeconds: Math.floor(process.uptime()), checkedAt: new Date() },
      dbOk ? 200 : 503,
    )
  }

  await requirePlatform(req)
  const [tenants, sessions, activeSessions, logs24h, errorCount] = await Promise.all([
    db.tenant.count(),
    db.authSession.count(),
    db.authSession.count({ where: { expiresAt: { gt: new Date() } } }),
    db.platformAuditLog.count({ where: { createdAt: { gte: new Date(Date.now() - 86400000) } } }),
    db.platformAuditLog.count({ where: { action: { contains: "error" }, createdAt: { gte: new Date(Date.now() - 86400000) } } }),
  ])

  const dbLabel = (process.env.DATABASE_URL || "").startsWith("postgres") ? "Database (PostgreSQL)" : "Database (SQLite)"
  return ok({
    health: {
      status: dbOk ? "operational" : "degraded",
      uptimeSeconds: Math.floor(process.uptime()),
      checkedAt: new Date(),
      services: [
        { name: dbLabel, status: dbOk ? "operational" : "down", latencyMs: dbLatency },
        { name: "Application (Next.js)", status: "operational", latencyMs: 0 },
        { name: "Background jobs (in-process)", status: "operational", note: "Payroll processing runs synchronously in this deployment" },
        { name: "Email delivery", status: "simulated", note: "SMTP provider configured but not wired in sandbox" },
      ],
    },
    metrics: {
      tenants, sessions: activeSessions, expiredSessions: sessions - activeSessions,
      platformEvents24h: logs24h, errorEvents24h: errorCount,
      nodeVersion: process.version,
      memoryMB: Math.round(process.memoryUsage().rss / 1048576),
    },
  })
})
