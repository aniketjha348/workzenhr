import { db } from "@/lib/db"
import { ok, requirePlatform, route } from "@/lib/server/api"

export const GET = route(async (req) => {
  await requirePlatform(req)
  const started = Date.now()
  let dbOk = false, dbLatency = -1
  try {
    await db.$queryRaw`SELECT 1`
    dbOk = true
    dbLatency = Date.now() - started
  } catch { dbOk = false }

  const [tenants, sessions, activeSessions, logs24h, errorCount] = await Promise.all([
    db.tenant.count(),
    db.authSession.count(),
    db.authSession.count({ where: { expiresAt: { gt: new Date() } } }),
    db.platformAuditLog.count({ where: { createdAt: { gte: new Date(Date.now() - 86400000) } } }),
    db.platformAuditLog.count({ where: { action: { contains: "error" }, createdAt: { gte: new Date(Date.now() - 86400000) } } }),
  ])

  return ok({
    health: {
      status: dbOk ? "operational" : "degraded",
      uptimeSeconds: Math.floor(process.uptime()),
      checkedAt: new Date(),
      services: [
        { name: "Database (SQLite)", status: dbOk ? "operational" : "down", latencyMs: dbLatency },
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
