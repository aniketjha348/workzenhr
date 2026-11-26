// ---------------------------------------------------------------------------
// Payroll run execution — the single implementation behind both paths.
//
// The work is split in two so the CPU-heavy part can run outside an HTTP request
// (worker container) without duplicating any logic:
//
//   preparePayrollRun()   pure reads + computation → rows, totals, warnings
//   persistNewPayrollRun() one transaction: run row + payslips + totals
//   fillQueuedPayrollRun()  same transaction, against a run row that already exists
//
// Correctness rule that must never change: the run row and its payslips are
// written in ONE transaction. A payroll that half-exists is worse than a payroll
// that did not run.
// ---------------------------------------------------------------------------
import { db, platformDb } from "@/lib/db"
import { ApiError } from "@/lib/server/api"
import { runWithTenantContext } from "@/lib/server/tenant-context"
import {
  computePayslip,
  pickEffectiveRules,
  unworkedDaysForPeriod,
  fiscalYearStart,
  monthsRemainingInFiscalYear,
  daysInMonth,
  type StatutoryConfigs,
  type StructureInput,
  type SalaryComponentInput,
} from "@/lib/payroll-engine"
import { readJson, readJsonArray } from "@/lib/server/json"
import { deriveLopDays } from "@/lib/payroll-engine/lop"

export type StructureRow = {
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
    tdsDeclarations: string
  } | null
}

export interface PayrollRunRequest {
  tenantId: string
  period: string
  confirmMissingAttendance: boolean
}

export interface PayslipRow {
  tenantId: string
  employeeId: string
  gross: number
  totalEarnings: number
  totalDeductions: number
  netPay: number
  earnings: string
  deductions: string
  taxBreakup: string
  structureId: string
}

export interface PreparedPayrollRun {
  period: string
  payslipRows: PayslipRow[]
  totals: { gross: number; deductions: number; net: number }
  failures: Array<{ employeeCode: string; reason: string }>
  warnings: { missingAttendance: string[]; exitedWithoutExitDate: string[]; missingRuleKeys: string[] }
  ruleStamps: unknown
  employeesWithLop: number
}

/** Latest structure whose effective date has been reached for the period. */
export function structureForPeriod(rows: StructureRow[], periodEnd: string): StructureRow | null {
  const applicable = rows.filter((s) => s.effectiveFrom <= periodEnd)
  if (applicable.length === 0) return null
  return applicable.sort((a, b) => (a.effectiveFrom === b.effectiveFrom ? b.id.localeCompare(a.id) : a.effectiveFrom < b.effectiveFrom ? 1 : -1))[0]
}

/** Parse-or-report variant: callers that do arithmetic must not treat "unreadable" as zero. */
function readBreakupSafe(raw: string): { breakup: Record<string, unknown>; ok: boolean } {
  if (!raw) return { breakup: {}, ok: false }
  try {
    const parsed = JSON.parse(raw) as unknown
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) return { breakup: {}, ok: false }
    return { breakup: parsed as Record<string, unknown>, ok: true }
  } catch {
    return { breakup: {}, ok: false }
  }
}

function readBreakup(raw: string): Record<string, unknown> {
  const parsed = readJson<Record<string, unknown>>(raw, {})
  return parsed && typeof parsed === "object" ? parsed : {}
}

/** Employee-declared annual deductions; malformed JSON just means "none declared". */
function readDeclarations(raw: string | null | undefined): StructureInput["declarations"] {
  if (!raw) return undefined
  const parsed = readJson<Record<string, unknown>>(raw, {})
  if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) return undefined
  return parsed as StructureInput["declarations"]
}

/**
 * Reads everything the period needs and computes every payslip.
 * Throws ApiError for the preflight failures a caller must fix first.
 */
export async function preparePayrollRun(input: PayrollRunRequest): Promise<PreparedPayrollRun> {
  const { tenantId: tid, period } = input
  const periodStart = `${period}-01`
  const periodEnd = `${period}-${String(daysInMonth(period)).padStart(2, "0")}`

  const [structureRows, rules] = await Promise.all([
    // Full effective-dated history: a revision scheduled for a future date is
    // stored inactive until its date, and the period picks the latest structure
    // whose effectiveFrom has been reached.
    db.salaryStructure.findMany({
      where: { tenantId: tid },
      include: {
        employee: {
          select: {
            id: true, employeeCode: true, joiningDate: true, exitDate: true,
            employmentStatus: true, deletedAt: true, ptState: true, taxRegime: true, tdsDeclarations: true,
          },
        },
      },
    }),
    db.payrollRule.findMany({ where: { tenantId: tid, isActive: true } }),
  ])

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
    // Exit proration needs a last working day. An employee marked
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
  const { map: ruleMap, stamps: ruleStamps } = pickEffectiveRules(rules, period)

  // No statutory configuration for this period means every rate would come from
  // hardcoded engine defaults (EPF 12%, TDS standard deduction, no PT slabs at
  // all). Payroll must never invent statutory rates silently: refuse and say
  // which rule set is missing.
  if (Object.keys(ruleMap).length === 0) {
    throw new ApiError(
      409,
      `No statutory payroll rules are in force for ${period}. Add or activate the payroll rule set for this period before running payroll.`,
      "RULES_MISSING",
    )
  }

  // Partial configuration is a warning, not a failure: the engine has documented
  // fallbacks per key, but the run must say which ones it fell back on.
  const MISSING_RULE_WARNINGS = ["EPF", "ESI", "PT", "TDS"].filter((key) => !(key in ruleMap))

  // Attendance: LOP comes from the record's own lopDays, with a fallback for
  // records marked before that column existed.
  const attendance = await db.attendanceRecord.findMany({
    where: { tenantId: tid, date: { startsWith: period } },
    select: { employeeId: true, status: true, lopDays: true, note: true },
  })
  const lopByEmployee = new Map<string, number>()
  const markedEmployees = new Set<string>()
  for (const a of attendance) {
    markedEmployees.add(a.employeeId)
    const derived = deriveLopDays(a)
    if (derived > 0) lopByEmployee.set(a.employeeId, (lopByEmployee.get(a.employeeId) || 0) + derived)
  }

  // Preflight: an unmaintained attendance register must not silently pay
  // everyone in full. The caller has to acknowledge the gap explicitly.
  const missingAttendance = eligible
    .map((s) => s.employee!)
    .filter((e) => !markedEmployees.has(e.id))
  if (missingAttendance.length > 0 && !input.confirmMissingAttendance) {
    throw new ApiError(
      409,
      `${missingAttendance.length} of ${eligible.length} employee(s) have no attendance for ${period}. Record attendance first, or resend with confirmMissingAttendance to process them without LOP.`,
      "MISSING_ATTENDANCE",
    )
  }

  // Fixed payslip allowances come from tenant settings, with the historical
  // 1600/1250 defaults when a tenant never configured them.
  const payslipAllowances = await tenantPayslipAllowances(tid)

  // Periods are "YYYY-MM" — derive the fiscal-year start as a PERIOD, not a date.
  const fyStartPeriod = fiscalYearStart(period).slice(0, 7)
  const priorPayslips = await db.payslip.findMany({
    where: {
      tenantId: tid,
      employeeId: { in: eligible.map((s) => s.employeeId) },
      payrollRun: { status: "PAID", period: { gte: fyStartPeriod, lt: period } },
    },
    select: { employeeId: true, totalEarnings: true, taxBreakup: true, employee: { select: { employeeCode: true } } },
  })
  const ytdByEmployee = new Map<string, { gross: number; tds: number; pt: number }>()
  const corruptYtd: string[] = []
  for (const payslip of priorPayslips) {
    const row = ytdByEmployee.get(payslip.employeeId) || { gross: 0, tds: 0, pt: 0 }
    row.gross += payslip.totalEarnings
    // A prior payslip whose statutory JSON cannot be read used to contribute zero
    // YTD TDS/PT, which silently over-deducts tax for the rest of the year. Treat
    // it as a blocking data problem instead of a number.
    const parsed = readBreakupSafe(payslip.taxBreakup)
    if (!parsed.ok) {
      corruptYtd.push(payslip.employee?.employeeCode || payslip.employeeId)
      ytdByEmployee.set(payslip.employeeId, row)
      continue
    }
    const tdsBlock = parsed.breakup.TDS as { monthly?: number } | undefined
    const ptBlock = parsed.breakup.PT as { amount?: number } | undefined
    row.tds += Number(tdsBlock?.monthly) || 0
    row.pt += Number(ptBlock?.amount) || 0
    ytdByEmployee.set(payslip.employeeId, row)
  }
  if (corruptYtd.length > 0) {
    const sample = corruptYtd.slice(0, 5).join(", ")
    throw new ApiError(
      409,
      `${corruptYtd.length} prior payslip(s) have unreadable statutory data (${sample}${corruptYtd.length > 5 ? ", …" : ""}). YTD TDS/PT cannot be trusted for them — repair those payslips before running payroll.`,
      "CORRUPT_PRIOR_PAYSLIP",
    )
  }

  let tg = 0, td = 0, tn = 0
  let lopEmployees = 0
  const failures: Array<{ employeeCode: string; reason: string }> = []
  const payslipRows: PayslipRow[] = []

  for (const s of eligible) {
    const employee = s.employee!
    const attendanceLop = lopByEmployee.get(s.employeeId) || 0
    const joinExitLop = unworkedDaysForPeriod(period, employee.joiningDate ?? null, employee.exitDate ?? null)
    const lopDays = attendanceLop + joinExitLop
    if (lopDays > 0) lopEmployees++
    const ytd = ytdByEmployee.get(s.employeeId) || { gross: 0, tds: 0, pt: 0 }
    try {
      const calc = computePayslip(
        {
          grossMonthly: s.grossMonthly,
          basicPercent: s.basicPercent,
          hraPercent: s.hraPercent,
          components: readJsonArray<SalaryComponentInput>(s.components),
          allowances: payslipAllowances,
          period,
          lopDays,
          ytdGross: ytd.gross,
          ytdTds: ytd.tds,
          ytdPt: ytd.pt,
          monthsRemaining: monthsRemainingInFiscalYear(period, employee.joiningDate, employee.exitDate),
          ptState: employee.ptState || undefined,
          taxRegime: employee.taxRegime === "OLD" ? "OLD" : "NEW",
          declarations: readDeclarations(employee.tdsDeclarations),
        },
        ruleMap as StatutoryConfigs,
      )
      const taxBreakup = { ...calc.taxBreakup, rules: ruleStamps, lopDays }
      payslipRows.push({
        tenantId: tid, employeeId: s.employeeId,
        gross: calc.gross, totalEarnings: calc.totalEarnings, totalDeductions: calc.totalDeductions, netPay: calc.netPay,
        earnings: JSON.stringify(calc.earnings), deductions: JSON.stringify(calc.deductions), taxBreakup: JSON.stringify(taxBreakup),
        structureId: s.id,
      })
      tg += calc.totalEarnings; td += calc.totalDeductions; tn += calc.netPay
    } catch (error) {
      failures.push({ employeeCode: employee.employeeCode, reason: (error as Error).message })
    }
  }

  if (payslipRows.length === 0) {
    throw new ApiError(
      422,
      `Payroll could not be computed for any employee: ${failures.map((f) => `${f.employeeCode} (${f.reason})`).join("; ")}`,
      "PAYROLL_COMPUTE_FAILED",
    )
  }

  return {
    period,
    payslipRows,
    totals: { gross: tg, deductions: td, net: tn },
    failures,
    warnings: {
      missingAttendance: missingAttendance.map((e) => e.employeeCode),
      exitedWithoutExitDate: skippedExited,
      missingRuleKeys: MISSING_RULE_WARNINGS,
    },
    ruleStamps,
    employeesWithLop: lopEmployees,
  }
}

function translateWriteError(e: unknown): never {
  const code = (e as { code?: string }).code
  if (code === "P2002") {
    const target = String((e as { meta?: { target?: unknown } }).meta?.target || "")
    if (target.includes("payslip")) {
      throw new ApiError(409, "A duplicate salary structure exists for one or more employees. Remove the duplicate structure and retry.", "DUPLICATE_STRUCTURE")
    }
    throw new ApiError(409, "A payroll run for this period already exists", "DUPLICATE_RUN")
  }
  throw e
}

export interface PersistedRunMeta {
  tenantId: string
  period: string
  note?: string | null
  actorEmail: string
}

/** Creates the run row and its payslips in one transaction. */
export async function persistNewPayrollRun(prepared: PreparedPayrollRun, meta: PersistedRunMeta) {
  try {
    const updated = await db.$transaction(async (tx) => {
      const run = await tx.payrollRun.create({
        data: {
          tenantId: meta.tenantId,
          period: meta.period,
          status: "DRAFT",
          processedBy: meta.actorEmail,
          processedAt: new Date(),
          note: meta.note ?? null,
        },
      })
      await tx.payslip.createMany({ data: prepared.payslipRows.map((row) => ({ ...row, payrollRunId: run.id })) })
      return tx.payrollRun.update({
        where: { id: run.id },
        data: {
          employeeCount: prepared.payslipRows.length,
          totalGross: prepared.totals.gross,
          totalDeductions: prepared.totals.deductions,
          totalNet: prepared.totals.net,
        },
      })
    })
    return updated
  } catch (e) {
    translateWriteError(e)
  }
}

/**
 * Fills a run row that was created (and dispatched) before the computation ran.
 *
 * Idempotent for retries, but only while the run is still an empty DRAFT: the
 * claim below refuses to write into a run a human has already approved or paid.
 * Without it, approving the empty queued run and letting the worker finish later
 * replaced the numbers the owner signed off on, with no audit trail.
 */
export async function fillQueuedPayrollRun(prepared: PreparedPayrollRun, meta: { tenantId: string; runId: string; actorEmail: string }) {
  try {
    return await db.$transaction(async (tx) => {
      // Atomic claim: status + emptiness + tenant, in one statement.
      const claimed = await tx.payrollRun.updateMany({
        where: { id: meta.runId, tenantId: meta.tenantId, status: "DRAFT", employeeCount: 0 },
        data: { processedAt: new Date() },
      })
      if (claimed.count !== 1) {
        throw new ApiError(
          409,
          "This payroll run is no longer an empty draft — it was approved, cancelled or already filled. The queued job will not overwrite it.",
          "RUN_NOT_FILLABLE",
        )
      }
      await tx.payslip.deleteMany({ where: { payrollRunId: meta.runId, tenantId: meta.tenantId } })
      await tx.payslip.createMany({ data: prepared.payslipRows.map((row) => ({ ...row, payrollRunId: meta.runId })) })
      return tx.payrollRun.update({
        where: { id: meta.runId },
        data: {
          employeeCount: prepared.payslipRows.length,
          totalGross: prepared.totals.gross,
          totalDeductions: prepared.totals.deductions,
          totalNet: prepared.totals.net,
          processedBy: meta.actorEmail,
          processedAt: new Date(),
        },
      })
    })
  } catch (e) {
    translateWriteError(e)
  }
}

/** Cheap size estimate used to decide synchronous vs queued execution. */
export async function estimatePayrollSize(tenantId: string): Promise<number> {
  const rows = await db.salaryStructure.groupBy({ by: ["employeeId"], where: { tenantId } })
  return rows.length
}

/**
 * Deletes payroll runs that were queued but never filled.
 *
 * The route creates the run row before dispatching so the caller gets an id; if
 * the process dies between those two steps the row stays behind with zero
 * payslips. Without a sweeper that empty draft sits in the UI forever (observed:
 * a crashed dispatch left a 2026-07 run with 0 payslips).
 *
 * Cross-tenant by nature, but every query stays tenant-scoped: the tenant list
 * comes from the platform DB and each tenant's rows are touched inside its own
 * tenant context, so both the app-layer guard and Postgres RLS stay satisfied.
 */
export async function sweepOrphanedPayrollRuns(olderThanMinutes = Number(process.env.PAYROLL_ORPHAN_AFTER_MINUTES || 60)): Promise<number> {
  const cutoff = new Date(Date.now() - olderThanMinutes * 60_000)
  const tenants = await platformDb.tenant.findMany({
    where: { status: { not: "DELETED" } },
    select: { id: true },
  })

  let removed = 0
  for (const tenant of tenants) {
    removed += await runWithTenantContext(tenant.id, async () => {
      let count = 0
      const orphans = await db.payrollRun.findMany({
        where: { tenantId: tenant.id, status: "DRAFT", employeeCount: 0, createdAt: { lt: cutoff } },
        select: { id: true, period: true },
      })
      for (const orphan of orphans) {
        const payslips = await db.payslip.count({ where: { payrollRunId: orphan.id, tenantId: tenant.id } })
        if (payslips > 0) continue // partly filled: a human must look at it
        await db.payrollRun.delete({ where: { id: orphan.id, tenantId: tenant.id } })
        count++
      }
      return count
    })
  }
  if (removed > 0) console.warn(`[payroll] removed ${removed} orphaned queued run(s)`)
  return removed
}

/**
 * The tenant's configured payslip allowances (settings.payslipAllowances), with
 * the documented legacy defaults. Shared by payroll computation and structure
 * validation so the two cannot disagree about the fixed allowance block.
 */
export async function tenantPayslipAllowances(tenantId: string): Promise<{ conveyance: number; medical: number }> {
  const row = await db.tenantSetting.findUnique({ where: { tenantId }, select: { data: true } })
  const configured = readJson<{ payslipAllowances?: { conveyance?: number; medical?: number } }>(row?.data, {})
  return {
    conveyance: configured.payslipAllowances?.conveyance ?? 1600,
    medical: configured.payslipAllowances?.medical ?? 1250,
  }
}
