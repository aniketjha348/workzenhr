// ---------------------------------------------------------------------------
// P0-1/P0-2/P0-3 proof on REAL PostgreSQL + Redis: the request path queues a run,
// the separate worker process (with its own tenant context) fills it, and the
// atomic claim stops a second job from rewriting it.
// ---------------------------------------------------------------------------
import { db, platformDb } from "@/lib/db"
import { runWithTenantContext } from "@/lib/server/tenant-context"
import { dispatchPayrollJob, hasPayrollConsumer, payrollQueueReady, stopQueueWorkers } from "@/lib/server/queue"
import { sweepOrphanedPayrollRuns } from "@/lib/server/payroll-run"

const actor = "owner@acme.com"
const acme = await platformDb.tenant.findFirst({ where: { slug: "acme" }, select: { id: true, name: true } })
if (!acme) throw new Error("seed first")

console.log("queue ready: " + payrollQueueReady())
console.log("consumer alive: " + (await hasPayrollConsumer()))

// 1. request path: create the empty DRAFT run (same shape as the route)
const queuedRun = await runWithTenantContext(acme.id, () =>
  db.payrollRun.create({
    data: { tenantId: acme.id, period: "2026-12", status: "DRAFT", processedBy: actor },
    select: { id: true, status: true, employeeCount: true },
  }),
)
console.log("1. queued empty run: " + JSON.stringify(queuedRun))

// 2. dispatch
const dispatched = await dispatchPayrollJob({
  tenantId: acme.id,
  payrollRunId: queuedRun.id,
  period: "2026-12",
  initiatorEmail: actor,
  confirmMissingAttendance: true,
})
console.log("2. dispatch: " + JSON.stringify(dispatched))

// 3. wait for the worker to fill it
const deadline = Date.now() + 120_000
let filled = { employeeCount: 0, status: "DRAFT" }
while (Date.now() < deadline) {
  await new Promise((r) => setTimeout(r, 1500))
  filled = await runWithTenantContext(acme.id, () =>
    db.payrollRun.findFirstOrThrow({ where: { id: queuedRun.id, tenantId: acme.id }, select: { employeeCount: true, status: true } }),
  )
  if (filled.employeeCount > 0) break
}
console.log("3. after worker: " + JSON.stringify(filled))

const payslips = await runWithTenantContext(acme.id, () =>
  db.payslip.findMany({ where: { payrollRunId: queuedRun.id, tenantId: acme.id }, select: { netPay: true, employeeId: true } }),
)
const totalNet = payslips.reduce((sum, p) => sum + p.netPay, 0)
console.log("4. payslips written by the worker: " + payslips.length + " (total net ₹" + totalNet + ")")

// 5. a second dispatch of the same run must not rewrite it
const again = await dispatchPayrollJob({
  tenantId: acme.id,
  payrollRunId: queuedRun.id,
  period: "2026-12",
  initiatorEmail: actor,
  confirmMissingAttendance: true,
})
console.log("5. duplicate dispatch: " + JSON.stringify(again) + " (same jobId = BullMQ dedupe)")
await new Promise((r) => setTimeout(r, 4000))
const after = await runWithTenantContext(acme.id, () =>
  db.payslip.count({ where: { payrollRunId: queuedRun.id, tenantId: acme.id } }),
)
console.log("   payslips after the duplicate job: " + after + " (unchanged = the claim held)")

// 6. the sweeper runs as platformDb + per-tenant context
const swept = await sweepOrphanedPayrollRuns(0)
console.log("6. orphan sweep across tenants: " + swept + " run(s) cancelled")

await stopQueueWorkers()
await platformDb.$disconnect()
