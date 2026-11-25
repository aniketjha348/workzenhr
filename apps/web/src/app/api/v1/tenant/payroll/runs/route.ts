import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, assertPayrollStaff } from "@/lib/server/api"
import { computePayslip, pickEffectiveRules, unworkedDaysForPeriod, fiscalYearStart, monthsRemainingInFiscalYear, type StatutoryConfigs } from "@/lib/payroll-engine"
import { payrollPeriodSchema } from "@/lib/payroll-engine/validation"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  const tid = ctx.tenant.id
  const runs = await db.payrollRun.findMany({ where: { tenantId: tid }, orderBy: { period: "desc" } })
  return ok({ runs })
})

const createSchema = z.object({ period: payrollPeriodSchema, note: z.string().max(200).optional() })

// Create a draft payroll run and immediately PROCESS (compute) it.
// Approving + marking paid are separate, permissioned steps.
//
// Business rules honoured here:
//   • statutory rules are resolved by EFFECTIVE DATE for the period — the
//     versioned rule set in force on the 1st of that month (never "any active row")
//   • loss-of-pay (LOP) days are derived from attendance records of the period
//     (ABSENT = 1 day, HALF_DAY = ½ day) and prorate the month's earnings;
//     mid-month joinings prorate the same way
//   • employees who had not joined by period end are excluded entirely
export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:manage")
  const tid = ctx.tenant.id
  const body = await parseBody(req, createSchema)

  const existing = await db.payrollRun.findUnique({ where: { tenantId_period: { tenantId: tid, period: body.period } } })
  if (existing) throw new ApiError(409, `A payroll run for ${body.period} already exists (${existing.status.toLowerCase()})`)

  const [structures, rules] = await Promise.all([
    db.salaryStructure.findMany({ where: { tenantId: tid, isActive: true }, include: { employee: true } }),
    db.payrollRule.findMany({ where: { tenantId: tid, isActive: true } }),
  ])

  // Rule set in force for this period (effective-dated, version-stamped)
  const { map: ruleMap, stamps: ruleStamps } = pickEffectiveRules(rules, body.period)

  const eligible = structures.filter((s) => {
    const e = s.employee
    if (!e || e.deletedAt) return false
    // Active only: exclude employees whose exit date already passed the period.
    // exitDate is the employee's last working day, so the 1st is still payable.
    if (e.exitDate && e.exitDate < `${body.period}-01`) return false
    return e.joiningDate <= `${body.period}-31`
  })
  if (eligible.length === 0) throw new ApiError(409, "No active salary structures found — add salary structures first")

  // LOP days per employee from the period's attendance records
  const attendance = await db.attendanceRecord.findMany({
    where: { tenantId: tid, date: { startsWith: body.period } },
    select: { employeeId: true, status: true },
  })
  const lopByEmployee = new Map<string, number>()
  for (const a of attendance) {
    if (a.status === "ABSENT") lopByEmployee.set(a.employeeId, (lopByEmployee.get(a.employeeId) || 0) + 1)
    else if (a.status === "HALF_DAY") lopByEmployee.set(a.employeeId, (lopByEmployee.get(a.employeeId) || 0) + 0.5)
  }

  const fyStart = fiscalYearStart(body.period)
  const priorPayslips = await db.payslip.findMany({
    where: { tenantId: tid, employeeId: { in: eligible.map((s) => s.employeeId) }, payrollRun: { status: "PAID", period: { gte: fyStart, lt: body.period } } },
    select: { employeeId: true, totalEarnings: true },
  })
  const ytdByEmployee = new Map<string, number>()
  for (const payslip of priorPayslips) ytdByEmployee.set(payslip.employeeId, (ytdByEmployee.get(payslip.employeeId) || 0) + payslip.totalEarnings)

  let tg = 0, td = 0, tn = 0
  let lopEmployees = 0
  const payslipData: Array<{
    tenantId: string; payrollRunId: string; employeeId: string; gross: number; totalEarnings: number
    totalDeductions: number; netPay: number; earnings: string; deductions: string; taxBreakup: string
  }> = []
  for (const s of eligible) {
    // attendance LOP + joining/exit proration, folded into one LOP day count
    const attendanceLop = lopByEmployee.get(s.employeeId) || 0
    const joinExitLop = unworkedDaysForPeriod(body.period, s.employee?.joiningDate ?? null, s.employee?.exitDate ?? null)
    const lopDays = attendanceLop + joinExitLop
    if (lopDays > 0) lopEmployees++
    const calc = computePayslip(
      {
        grossMonthly: s.grossMonthly, basicPercent: s.basicPercent, hraPercent: s.hraPercent,
        components: JSON.parse(s.components), period: body.period, lopDays,
        ytdGross: ytdByEmployee.get(s.employeeId) || 0,
        monthsRemaining: monthsRemainingInFiscalYear(body.period, s.employee?.joiningDate, s.employee?.exitDate),
      },
      ruleMap as StatutoryConfigs,
    )
    const taxBreakup = { ...calc.taxBreakup, rules: ruleStamps }
    payslipData.push({
      tenantId: tid, payrollRunId: "", employeeId: s.employeeId,
      gross: calc.gross, totalEarnings: calc.totalEarnings, totalDeductions: calc.totalDeductions, netPay: calc.netPay,
      earnings: JSON.stringify(calc.earnings), deductions: JSON.stringify(calc.deductions), taxBreakup: JSON.stringify(taxBreakup),
    })
    tg += calc.gross; td += calc.totalDeductions; tn += calc.netPay
  }
  const updated = await db.$transaction(async (tx) => {
    const run = await tx.payrollRun.create({
      data: { tenantId: tid, period: body.period, status: "DRAFT", processedBy: ctx.user.email, processedAt: new Date(), note: body.note },
    })
    await tx.payslip.createMany({ data: payslipData.map((row) => ({ ...row, payrollRunId: run.id })) })
    return tx.payrollRun.update({
      where: { id: run.id },
      data: { employeeCount: eligible.length, totalGross: tg, totalDeductions: td, totalNet: tn },
    })
  })
  await auditTenant(tid, ctx.user, "payroll.processed", { entityType: "PayrollRun", entityId: updated.id, meta: { period: body.period, employees: eligible.length, net: tn, rules: ruleStamps, employeesWithLop: lopEmployees } })
  return ok({ ok: true, run: updated, message: `Processed ${eligible.length} payslips for ${body.period}${lopEmployees ? ` (${lopEmployees} prorated for LOP/joining)` : ""}.`, ruleStamps }, 201)
})
