// ---------------------------------------------------------------------------
// Payroll computation engine (pure functions — shared by API + seed).
//
// DESIGN PRINCIPLE: no statutory rate is hardcoded here. Every rate, ceiling,
// slab and threshold is read from tenant PayrollRule rows (versioned +
// effective-dated), so compliance updates are configuration changes, not
// code changes. `pickEffectiveRules()` resolves the rule set that is in force
// on a payroll period, honouring effectiveFrom + version ordering.
//
// Covers (all config-driven):
//   EPF  — employee 12% on capped wage; employer split (EPS / EPF / EDLI /
//          admin charges) surfaced as employer cost
//   ESI  — employee + employer on earned wages, eligibility on full wage
//   PT   — state slabs, February override (e.g. Maharashtra ₹300), annual cap
//   LWF  — Labour Welfare Fund flat employee/employer amounts (state-wise)
//   GRATUITY — monthly provisioning (15/26 ÷ 12 ≈ 4.81% of basic)
//   TDS  — regime-aware (NEW/OLD): standard deduction, 80C (OLD only),
//          Section 87A rebate, surcharge with marginal relief, 4% cess
//   LOP  — loss-of-pay days prorate the month (attendance-driven)
//
// ENGINE REVIEW NOTE: production rollout requires sign-off from payroll
// compliance (EPF/ESI/PT/TDS rules change every fiscal year; verify the
// seeded rule set against the latest notifications — see COMPLIANCE.md).
// ---------------------------------------------------------------------------
export interface SalaryComponentInput {
  name: string
  type: "EARNING" | "DEDUCTION"
  amount: number
}

export interface StructureInput {
  grossMonthly: number
  basicPercent: number
  hraPercent: number
  components: SalaryComponentInput[]
  /**
   * Tenant-configured fixed allowances. Absent values fall back to the
   * historical defaults (1600 conveyance + 1250 medical), which used to be
   * hardcoded in the engine itself.
   */
  allowances?: { conveyance?: number; medical?: number }
  /** Payroll period "YYYY-MM" — enables days-in-month proration + PT February. */
  period?: string
  /** Prior paid earnings in the same financial year. */
  ytdGross?: number
  /** Remaining months in the financial year, including the current period. */
  monthsRemaining?: number
  /** Loss-of-pay days in the period (attendance-driven). Prorates earnings. */
  lopDays?: number
  /** TDS already deducted earlier in the financial year (cumulative method). */
  ytdTds?: number
  /** Professional tax already deducted earlier in the financial year (annual cap). */
  ytdPt?: number
  /** Per-employee PT state override (falls back to the tenant rule config). */
  ptState?: string
  /** Per-employee tax regime override (falls back to the tenant rule config). */
  taxRegime?: "NEW" | "OLD"
  /**
   * Employee-declared annual tax-saving investments/deductions (OLD regime).
   * Amounts are ANNUAL rupees declared by the employee; HR verifies proofs.
   * Only chapter VI-A items — the NEW regime ignores them entirely.
   */
  declarations?: {
    section80C?: number
    section80CCD1B?: number
    section80D?: number
    homeLoanInterest?: number
    hraExemption?: number
  }
}

export interface StatutoryConfigs {
  [ruleKey: string]: Record<string, unknown> | undefined
}

export interface Line {
  name: string
  amount: number
}

export interface PayslipComputation {
  gross: number
  earnings: Line[]
  deductions: Line[]
  totalEarnings: number
  totalDeductions: number
  netPay: number
  taxBreakup: Record<string, unknown>
}
function asNum(v: unknown, fallback = 0): number {
  const n = typeof v === "number" ? v : parseFloat(String(v ?? ""))
  return Number.isFinite(n) ? n : fallback
}

function round(n: number): number {
  if (!Number.isFinite(n)) return 0
  // Float-safe round-half-up for money: 25000 × 4.81% evaluates to
  // 1202.4999999999998 in IEEE-754 and must still round to 1203. The relative
  // nudge only affects values within floating-point error of a .5 boundary.
  return Math.round(n + Math.sign(n) * Math.abs(n) * 4 * Number.EPSILON)
}

export { asNum, round }
export function daysInMonth(period: string): number {
  const m = /^(\d{4})-(\d{2})$/.exec(period)
  if (!m) throw new Error(`Invalid payroll period: ${period}`)
  const year = Number(m[1])
  const month = Number(m[2])
  if (year < 2000 || year > 2100 || month < 1 || month > 12) throw new Error(`Invalid payroll period: ${period}`)
  return new Date(year, month, 0).getDate()
}
export function annualSlabTax(taxable: number, slabs: Array<{ from?: number; to?: number; rate?: number }>): number {
  let tax = 0
  for (const s of slabs) {
    const from = asNum(s.from)
    const to = s.to == null ? Infinity : asNum(s.to)
    const rate = asNum(s.rate)
    if (taxable > from) tax += (Math.min(taxable, to) - from) * (rate / 100)
  }
  return tax
}

export function ptFromSlabs(earned: number, slabs: Array<{ min?: number; max?: number; amount?: number }>): number {
  for (const s of slabs) {
    const min = asNum(s.min)
    const max = s.max == null ? Infinity : asNum(s.max)
    if (earned > min && earned <= max) return asNum(s.amount)
  }
  return 0
}