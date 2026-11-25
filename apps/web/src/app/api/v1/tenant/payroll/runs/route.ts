import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, assertPayrollStaff } from "@/lib/server/api"
import {
  computePayslip,
  pickEffectiveRules,
  unworkedDaysForPeriod,
  fiscalYearStart,
  monthsRemainingInFiscalYear,
  daysInMonth,
  type StatutoryConfigs,
} from "@/lib/payroll-engine"
import { payrollPeriodSchema } from "@/lib/payroll-engine/validation"
import { localNow } from "@/lib/time-ist"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  const tid = ctx.tenant.id
  const runs = await db.payrollRun.findMany({ where: { tenantId: tid }, orderBy: { period: "desc" } })
  return ok({ runs })
})

const createSchema = z.object({
  period: payrollPeriodSchema,
  note: z.string().max(200).optional(),
  /** Payroll is allowed to proceed with employees who have no attendance yet. */
  confirmMissingAttendance: z.boolean().default(false),
})

type StructureRow = {
  id: string
  employeeId: string
  effectiveFrom: string
  grossMonthly: number
  basicPercent: number
  hraPercent: number
  components: string
  employee: {
    id: string
    employeeCode: string
    joiningDate: string
    exitDate: string | null
    employmentStatus: string
    deletedAt: Date | null
    ptState: string | null
    taxRegime: string
  } | null
}

/** Latest structure whose effective date has been reached for the period. */
function structureForPeriod(rows: StructureRow[], periodEnd: string): StructureRow | null {
  const applicable = rows.filter((s) => s.effectiveFrom <= periodEnd)
  if (applicable.length === 0) return null
  return applicable.sort((a, b) => (a.effectiveFrom === b.effectiveFrom ? b.id.localeCompare(a.id) : a.effectiveFrom < b.effectiveFrom ? 1 : -1))[0]
}

function readBreakup(raw: string): Record<string, unknown> {
  try {
    const parsed = JSON.parse(raw) as Record<string, unknown>
    return parsed && typeof parsed === "object" ? parsed : {}
  } catch {
    return {}
  }
}

// Create a draft payroll run and immediately PROCESS (compute) it.
// Approving + marking paid are separate, permissioned steps.
export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:manage")
  const tid = ctx.tenant.id
  const body = await parseBody(req, createSchema)

  const existing = await db.payrollRun.findUnique({ where: { tenantId_period: { tenantId: tid, period: body.period } } })
  if (existing) throw new ApiError(409, `A payroll run for ${body.period} already exists (${existing.status.toLowerCase()})`)
  if (body.period > localNow(ctx.tenant.timezone).date.slice(0, 7)) {
    throw new ApiError(422, "Payroll cannot be processed for a future period", "FUTURE_PERIOD")
  }

  const periodStart = `${body.period}-01`
  const periodEnd = `${body.period}-${String(daysInMonth(body.period)).padStart(2, "0")}`

  const [structureRows, rules] = await Promise.all([
    // Query the full effective-dated history: a revision scheduled for a future
    // date is stored inactive until its date, and the period selects the latest
    // structure whose effectiveFrom has been reached.
    db.salaryStructure.findMany({
      where: { tenantId: tid },
      include: {
        employee: {
          select: {
            id: true, employeeCode: true, joiningDate: true, exitDate: true,
            employmentStatus: true, deletedAt: true, ptState: true, taxRegime: true,
          },
        },
      },
    }),
    db.payrollRule.findMany({ where: { tenantId: tid, isActive: true } }),
  ])

  // One structure per employee (latest effective date ≤ period end).
  const byEmployee = new Map<string, StructureRow[]>()
  for (const row of structureRows as StructureRow[]) {
    if (!row.employee || row.employee.deletedAt) continue
    const list = byEmployee.get(row.employeeId) || []
    list.push(row)
    byEmployee.set(row.employeeId, list)
  }

  const eligible: StructureRow[] = []
  const skippedExited: string[] = []
  for (const rows of byEmployee.values()) {
    const employee = rows[0]?.employee
    if (!employee) continue
    const structure = structureForPeriod(rows, periodEnd)
    if (!structure) continue // no structure in force for this period yet
    if (employee.joiningDate > periodEnd) continue
    if (employee.exitDate && employee.exitDate < periodStart) continue
    // Exit proration requires a last working day. An employee marked
    // EXITED/TERMINATED without one would otherwise be paid every month.
    if (!employee.exitDate && (employee.employmentStatus === "EXITED" || employee.employmentStatus === "TERMINATED")) {
      skippedExited.push(employee.employeeCode)
      continue
    }
    eligible.push(structure)
  }

  if (eligible.length === 0) {
    throw new ApiError(
      409,
      skippedExited.length
        ? `No payable employees. ${skippedExited.length} exited employee(s) have no last working day set — add their exit date first.`
        : "No active salary structures found — add salary structures first",
      "NO_PAYABLE_EMPLOYEES",
    )
  }

  // Rule set in force for this period (effective-dated, version-stamped)
  const { map: ruleMap, stamps: ruleStamps } = pickEffectiveRules(rules, body.period)

  // Attendance: LOP days come from the record's own lopDays (unpaid leave /
  // half day), with a fallback for records marked before that column existed.
  const attendance = await db.attendanceRecord.findMany({
    where: { tenantId: tid, date: { startsWith: body.period } },
    select: { employeeId: true, status: true, lopDays: true, note: true },
  })
  const lopByEmployee = new Map<string, number>()
  const markedEmployees = new Set<string>()
  for (const a of attendance) {
    markedEmployees.add(a.employeeId)
    // An approved (paid) half-day carries lopDays = 0, so never infer LOP from
    // HALF_DAY alone. Legacy rows without the column fall back to status.
    const explicit = Number(a.lopDays) || 0
    const approvedLeave = (a.note || "").startsWith("Approved leave:")
    const derived = explicit > 0
      ? explicit
      : a.status === "ABSENT"
        ? 1
        : a.status === "HALF_DAY" && !approvedLeave
          ? 0.5
          : 0
    if (derived > 0) lopByEmployee.set(a.employeeId, (lopByEmployee.get(a.employeeId) || 0) + derived)
  }

  // Preflight: an unmaintained attendance register must not silently pay
  // everyone in full. The caller has to acknowledge the gap explicitly.
  const missingAttendance = eligible
    .map((s) => s.employee!)
    .filter((e) => !markedEmployees.has(e.id))
  if (missingAttendance.length > 0 && !body.confirmMissingAttendance) {
    throw new ApiError(
      409,
      `${missingAttendance.length} of ${eligible.length} employee(s) have no attendance for ${body.period}. Record attendance first, or resend with confirmMissingAttendance to process them without LOP.`,
      "MISSING_ATTENDANCE",
    )
  }

  // Periods are "YYYY-MM" — derive the fiscal-year start as a PERIOD, not a date.
  const fyStartPeriod = fiscalYearStart(body.period).slice(0, 7)
  const priorPayslips = await db.payslip.findMany({
    where: {
      tenantId: tid,
      employeeId: { in: eligible.map((s) => s.employeeId) },
      payrollRun: { status: "PAID", period: { gte: fyStartPeriod, lt: body.period } },
    },
    select: { employeeId: true, totalEarnings: true, taxBreakup: true },
  })
  const ytdByEmployee = new Map<string, { gross: number; tds: number; pt: number }>()
  for (const payslip of priorPayslips) {
    const row = ytdByEmployee.get(payslip.employeeId) || { gross: 0, tds: 0, pt: 0 }
    row.gross += payslip.totalEarnings
    const breakup = readBreakup(payslip.taxBreakup)
    const tdsBlock = breakup.TDS as { monthly?: number } | undefined
    const ptBlock = breakup.PT as { amount?: number } | undefined
    row.tds += Number(tdsBlock?.monthly) || 0
    row.pt += Number(ptBlock?.amount) || 0
    ytdByEmployee.set(payslip.employeeId, row)
  }

  let tg = 0, td = 0, tn = 0
  let lopEmployees = 0
  const failures: { employeeCode: string; reason: string }[] = []
  const payslipData: Array<{
    tenantId: string; payrollRunId: string; employeeId: string; gross: number; totalEarnings: number
    totalDeductions: number; netPay: number; earnings: string; deductions: string; taxBreakup: string
  }> = []

  for (const s of eligible) {
    const employee = s.employee!
    const attendanceLop = lopByEmployee.get(s.employeeId) || 0
    const joinExitLop = unworkedDaysForPeriod(body.period, employee.joiningDate ?? null, employee.exitDate ?? null)
    const lopDays = attendanceLop + joinExitLop
    if (lopDays > 0) lopEmployees++
    const ytd = ytdByEmployee.get(s.employeeId) || { gross: 0, tds: 0, pt: 0 }
    try {
      const calc = computePayslip(
        {
          grossMonthly: s.grossMonthly,
          basicPercent: s.basicPercent,
          hraPercent: s.hraPercent,
          components: JSON.parse(s.components),
          period: body.period,
          lopDays,
          ytdGross: ytd.gross,
          ytdTds: ytd.tds,
          ytdPt: ytd.pt,
          monthsRemaining: monthsRemainingInFiscalYear(body.period, employee.joiningDate, employee.exitDate),
          ptState: employee.ptState || undefined,
          taxRegime: employee.taxRegime === "OLD" ? "OLD" : "NEW",
        },
        ruleMap as StatutoryConfigs,
      )
      const taxBreakup = { ...calc.taxBreakup, rules: ruleStamps, lopDays }
      payslipData.push({
        tenantId: tid, payrollRunId: "", employeeId: s.employeeId,
        gross: calc.gross, totalEarnings: calc.totalEarnings, totalDeductions: calc.totalDeductions, netPay: calc.netPay,
        earnings: JSON.stringify(calc.earnings), deductions: JSON.stringify(calc.deductions), taxBreakup: JSON.stringify(taxBreakup),
      })
      tg += calc.totalEarnings; td += calc.totalDeductions; tn += calc.netPay
    } catch (error) {
      failures.push({ employeeCode: employee.employeeCode, reason: (error as Error).message })
    }
  }

  if (payslipData.length === 0) {
    throw new ApiError(422, `Payroll could not be computed for any employee: ${failures.map((f) => `${f.employeeCode} (${f.reason})`).join("; ")}`, "PAYROLL_COMPUTE_FAILED")
  }

  let updated
  try {
    updated = await db.$transaction(async (tx) => {
      const run = await tx.payrollRun.create({
        data: { tenantId: tid, period: body.period, status: "DRAFT", processedBy: ctx.user.email, processedAt: new Date(), note: body.note },
      })
      await tx.payslip.createMany({ data: payslipData.map((row) => ({ ...row, payrollRunId: run.id })) })
      return tx.payrollRun.update({
        where: { id: run.id },
        data: { employeeCount: payslipData.length, totalGross: tg, totalDeductions: td, totalNet: tn },
      })
    })
  } catch (e) {
    const code = (e as { code?: string }).code
    if (code === "P2002") {
      const target = String((e as { meta?: { target?: unknown } }).meta?.target || "")
      if (target.includes("payslip")) {
        throw new ApiError(409, "A duplicate salary structure exists for one or more employees. Remove the duplicate structure and retry.", "DUPLICATE_STRUCTURE")
      }
      throw new ApiError(409, `A payroll run for ${body.period} already exists`, "DUPLICATE_RUN")
    }
    throw e
  }

  await auditTenant(tid, ctx.user, "payroll.processed", {
    entityType: "PayrollRun",
    entityId: updated.id,
    meta: {
      period: body.period,
      employees: payslipData.length,
      net: tn,
      rules: ruleStamps,
      employeesWithLop: lopEmployees,
      missingAttendance: missingAttendance.length,
      failures: failures.length,
    },
  })
  return ok(
    {
      ok: true,
      run: updated,
      message: `Processed ${payslipData.length} payslips for ${body.period}${lopEmployees ? ` (${lopEmployees} prorated for LOP/joining)` : ""}.`,
      ruleStamps,
      warnings: {
        missingAttendance: missingAttendance.map((e) => e.employeeCode),
        failed: failures,
        exitedWithoutExitDate: skippedExited,
      },
    },
    201,
  )
})
