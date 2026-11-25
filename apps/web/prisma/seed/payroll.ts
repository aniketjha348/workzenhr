// Acme payroll: statutory rules, salary structures and payroll runs.
import { db, rand, pick, d, fmt, iso, monthKey, isWeekend, today } from "./helpers"
import { computePayslip, pickEffectiveRules, unworkedDaysForPeriod } from "../../src/lib/payroll-engine"
import { STATUTORY_FY2025_26, STATUTORY_FY2026_27 } from "../../src/lib/statutory-defaults"

export async function seedAcmePayroll(acmeId: string, empDefs: any[], empList: any[], year: number) {
  // salary structures + payroll rules (versioned, effective-dated) + payroll runs
  const ruleRows: { key: import("../../src/lib/statutory-defaults").StatutoryRuleKey; name: string; config: string; version: number; effectiveFrom: string; isActive: boolean }[] = []
  for (const def of [...STATUTORY_FY2025_26, ...STATUTORY_FY2026_27]) {
    const row = await db.payrollRule.create({
      data: {
        tenantId: acmeId, key: def.key, name: def.name, category: "STATUTORY",
        config: JSON.stringify(def.config), version: def.version, effectiveFrom: def.effectiveFrom, isActive: true,
      },
    })
    ruleRows.push({ key: def.key, name: row.name, config: row.config, version: row.version, effectiveFrom: row.effectiveFrom, isActive: row.isActive })
  }
  for (const el of empList) {
    const e = empDefs.find((x) => x.last === el.lastName)!
    await db.salaryStructure.create({
      data: {
        tenantId: acmeId, employeeId: el.id, effectiveFrom: `${year}-04-01`,
        grossMonthly: e.gross, basicPercent: e.gross > 100000 ? 45 : 50, hraPercent: e.gross > 100000 ? 18 : 20,
        components: JSON.stringify([]),
      },
    })
  }
  // LOP sources for seeded runs: attendance (current month) + joining proration
  const lopFor = async (empId: string, period: string) => {
    const absentish = await db.attendanceRecord.findMany({ where: { tenantId: acmeId, employeeId: empId, date: { startsWith: period } }, select: { status: true } })
    let lop = 0
    for (const a of absentish) {
      if (a.status === "ABSENT") lop += 1
      else if (a.status === "HALF_DAY") lop += 0.5
    }
    return lop
  }
  async function createPayrollRun(period: string, status: "DRAFT" | "APPROVED" | "PAID" | "CANCELLED", processedBy: string, approvedBy?: string) {
    // effective-dated rule set for this period (Mar 2026 → v1, from Apr 2026 → v2)
    const { map: effRules, stamps: ruleStamps } = pickEffectiveRules(ruleRows, period)
    const [py, pm] = period.split("-").map(Number)
    const isDraft = status === "DRAFT"
    const run = await db.payrollRun.create({
      data: {
        tenantId: acmeId, period, status, processedBy, approvedBy,
        processedAt: isDraft ? d(-3) : new Date(py, pm, 1), // processed on the 1st after month end
        approvedAt: status !== "DRAFT" ? new Date(py, pm, 2) : null,
        paidAt: status === "PAID" ? new Date(py, pm, 5) : null,
      },
    })
    let tg = 0, td = 0, tn = 0
    let empCount = 0
    for (const el of empList) {
      const e = empDefs.find((x) => x.last === el.lastName)!
      const employee = await db.employee.findUnique({ where: { id: el.id }, select: { joiningDate: true } })
      // eligibility: joined by period end (joining-proration applied as LOP days)
      if (!employee || employee.joiningDate > `${period}-31`) continue
      const lop = (await lopFor(el.id, period)) + unworkedDaysForPeriod(period, employee.joiningDate, null)
      const calc = computePayslip({ grossMonthly: e.gross, basicPercent: e.gross > 100000 ? 45 : 50, hraPercent: e.gross > 100000 ? 18 : 20, components: [], period, lopDays: lop }, effRules)
      await db.payslip.create({
        data: {
          tenantId: acmeId, payrollRunId: run.id, employeeId: el.id,
          gross: calc.gross, totalEarnings: calc.totalEarnings, totalDeductions: calc.totalDeductions, netPay: calc.netPay,
          earnings: JSON.stringify(calc.earnings), deductions: JSON.stringify(calc.deductions),
          taxBreakup: JSON.stringify({ ...calc.taxBreakup, rules: ruleStamps }),
        },
      })
      tg += calc.gross; td += calc.totalDeductions; tn += calc.netPay
      empCount++
    }
    await db.payrollRun.update({ where: { id: run.id }, data: { employeeCount: empCount, totalGross: tg, totalDeductions: td, totalNet: tn } })
    return run
  }
  // Mar 2026 (FY 2025-26 → v1 rules) — demonstrates effective-dated switching
  await createPayrollRun("2026-03", "PAID", "payroll@acme.com", "owner@acme.com")
  await createPayrollRun(monthKey(-2), "PAID", "payroll@acme.com", "owner@acme.com")
  await createPayrollRun(monthKey(-1), "PAID", "payroll@acme.com", "owner@acme.com")
  await createPayrollRun(monthKey(0), "DRAFT", "payroll@acme.com")
}
