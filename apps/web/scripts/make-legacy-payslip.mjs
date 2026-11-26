// Fixture for scripts/verify-legacy-ecr.sh: a payroll run whose payslip predates
// the EPF employer split (no EPF block at all, and no `structureId`).
import { PrismaClient } from "@prisma/client"
import { writeFileSync } from "node:fs"

const db = new PrismaClient()
const tenant = await db.tenant.findFirst({ where: { slug: "acme" } })
const employee = await db.employee.findFirst({ where: { tenantId: tenant.id }, orderBy: { employeeCode: "asc" } })
if (!tenant || !employee) throw new Error("seed the demo tenant first")

const period = "2026-05"
for (const stale of await db.payrollRun.findMany({ where: { tenantId: tenant.id, period }, select: { id: true } })) {
  await db.payslip.deleteMany({ where: { payrollRunId: stale.id } })
  await db.payrollRun.delete({ where: { id: stale.id } })
}

const earnings = [
  { name: "Basic Salary", amount: 20000 },
  { name: "House Rent Allowance", amount: 8000 },
  { name: "Conveyance Allowance", amount: 1600 },
  { name: "Medical Allowance", amount: 1250 },
  { name: "Special Allowance", amount: 9150 },
]
const deductions = [{ name: "EPF Employee", amount: 2400 }]

const run = await db.payrollRun.create({
  data: {
    tenantId: tenant.id,
    period,
    status: "APPROVED",
    employeeCount: 1,
    totalGross: 40000,
    totalDeductions: 2400,
    totalNet: 37600,
    processedBy: "legacy-fixture@local",
  },
})

await db.payslip.create({
  data: {
    tenantId: tenant.id,
    payrollRunId: run.id,
    employeeId: employee.id,
    gross: 40000,
    totalEarnings: 40000,
    totalDeductions: 2400,
    netPay: 37600,
    earnings: JSON.stringify(earnings),
    deductions: JSON.stringify(deductions),
    // Legacy row: no EPF/ESI/TDS blocks and no rule stamps.
    taxBreakup: JSON.stringify({ lopDays: 0, grossEarned: 40000 }),
    structureId: null,
  },
})

// Bun here runs as a Windows process: keep the id inside the project.
writeFileSync("db/legacy-run-id.txt", run.id)
console.log("legacy fixture ready:", run.id, "employee:", employee.employeeCode)
await db.$disconnect()
