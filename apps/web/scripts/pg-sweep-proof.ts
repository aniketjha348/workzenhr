// Proves the RLS-safe orphan sweeper: it enumerates tenants through the
// platform connection, then cancels each tenant's stale empty run inside that
// tenant's own context.
import { db, platformDb } from "@/lib/db"
import { runWithTenantContext } from "@/lib/server/tenant-context"
import { sweepOrphanedPayrollRuns } from "@/lib/server/payroll-run"

const tenants = await platformDb.tenant.findMany({ where: { status: { not: "DELETED" } }, select: { id: true, slug: true } })
console.log("tenants: " + tenants.map((t) => t.slug).join(", "))

// one orphan per tenant: empty DRAFT run, created an hour+ ago
for (const t of tenants) {
  await runWithTenantContext(t.id, () =>
    db.payrollRun.create({
      data: {
        tenantId: t.id,
        period: "2025-01",
        status: "DRAFT",
        processedBy: "sweeper-proof",
        createdAt: new Date(Date.now() - 3 * 60 * 60 * 1000),
      },
      select: { id: true },
    }),
  )
}
console.log("created " + tenants.length + " orphaned empty drafts (one per tenant)")

const swept = await sweepOrphanedPayrollRuns(60)
console.log("sweeper cancelled: " + swept + " run(s)")

for (const t of tenants) {
  const left = await runWithTenantContext(t.id, () =>
    db.payrollRun.count({ where: { tenantId: t.id, period: "2025-01" } }),
  )
  const cancelled = await runWithTenantContext(t.id, () =>
    db.payrollRun.count({ where: { tenantId: t.id, period: "2025-01", status: "CANCELLED" } }),
  )
  console.log("  " + t.slug + ": " + left + " rows, " + cancelled + " cancelled")
}

await platformDb.$disconnect()
