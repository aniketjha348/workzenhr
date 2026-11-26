// Verifies the worker's payroll path end-to-end against the dev database:
//   create empty run -> prepare -> fill (exactly what the worker does)
//   -> fill again (idempotency) -> cleanup
import { PrismaClient } from "@prisma/client"
import { preparePayrollRun, fillQueuedPayrollRun } from "../src/lib/server/payroll-run"

const db = new PrismaClient()
const PERIOD = "2026-06"

const tenant = await db.tenant.findFirst({ where: { slug: "acme" } })
if (!tenant) throw new Error("acme tenant missing — run the seed first")

// Clean any leftovers from an earlier attempt.
for (const stale of await db.payrollRun.findMany({ where: { tenantId: tenant.id, period: PERIOD }, select: { id: true } })) {
  await db.payslip.deleteMany({ where: { payrollRunId: stale.id } })
  await db.payrollRun.delete({ where: { id: stale.id } })
}

const queued = await db.payrollRun.create({
  data: { tenantId: tenant.id, period: PERIOD, status: "DRAFT", processedBy: "worker-check@local", note: "queue verification" },
})
console.log("1) queued run created:", queued.id, "payslips =", queued.employeeCount)

const prepared = await preparePayrollRun({ tenantId: tenant.id, period: PERIOD, confirmMissingAttendance: true })
console.log("2) prepared:", prepared.payslipRows.length, "payslips, net =", prepared.totals.net)

const filled = await fillQueuedPayrollRun(prepared, { tenantId: tenant.id, runId: queued.id, actorEmail: "worker-check@local" })
console.log("3) filled run:", filled.status, "employeeCount =", filled.employeeCount, "net =", filled.totalNet)

const again = await fillQueuedPayrollRun(prepared, { tenantId: tenant.id, runId: queued.id, actorEmail: "worker-check@local" })
const payslipCount = await db.payslip.count({ where: { payrollRunId: queued.id } })
console.log("4) refilled (idempotency): payslips =", payslipCount, "(expected", prepared.payslipRows.length + ")")

const sample = await db.payslip.findFirst({ where: { payrollRunId: queued.id }, select: { gross: true, totalEarnings: true, structureId: true, earnings: true } })
const earnings = JSON.parse(sample.earnings)
console.log("5) sample payslip: gross =", sample.gross, "earnings =", sample.totalEarnings, "structure stamped =", Boolean(sample.structureId))
console.log("   lines:", earnings.map((l) => `${l.name} ${l.amount}`).join(" | "))

const ok = filled.employeeCount === prepared.payslipRows.length
  && payslipCount === prepared.payslipRows.length
  && again?.employeeCount === filled.employeeCount
  && Boolean(sample.structureId)

// Cleanup regardless of outcome.
await db.payslip.deleteMany({ where: { payrollRunId: queued.id } })
await db.payrollRun.delete({ where: { id: queued.id } })
await db.$disconnect()

console.log(ok ? "RESULT: PASS" : "RESULT: FAIL")
process.exit(ok ? 0 : 1)
