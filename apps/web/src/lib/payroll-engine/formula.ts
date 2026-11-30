// Pure Zoho-style payroll formula helpers. No DB, no side effects.
// Existing statutory engine remains authoritative for EPF/ESI/PT/TDS.
export interface EarningComponent {
  name: string
  type: "EARNING"
  amount?: number
  percentOfGross?: number
  percentOfBasic?: number
  isTaxable: boolean
  isPfEligible: boolean
  isEsiEligible: boolean
}

export interface DeductionComponent {
  name: string
  type: "DEDUCTION"
  amount: number
  preTax: boolean
}

export interface SalaryFormula {
  basicPercent: number
  hraPercent: number
  earnings: EarningComponent[]
  deductions: DeductionComponent[]
}

export type ProrationBasis = "CALENDAR_DAYS" | "FIXED_30"

export interface ProrationInput {
  basis: ProrationBasis
  period: string // YYYY-MM
  paidDays: number
}

export function daysInPeriod(period: string): number {
  const [year, month] = period.split("-").map(Number)
  if (!year || !month || month < 1 || month > 12) throw new Error("Invalid payroll period")
  return new Date(Date.UTC(year, month, 0)).getUTCDate()
}

export function prorationFactor(input: ProrationInput): number {
  const denominator = input.basis === "FIXED_30" ? 30 : daysInPeriod(input.period)
  const paid = Math.max(0, Math.min(denominator, input.paidDays))
  return denominator > 0 ? paid / denominator : 0
}

export function computeFormulaEarnings(formula: SalaryFormula, grossMonthly: number) {
  const basic = Math.round((grossMonthly * formula.basicPercent) / 100)
  const hra = Math.round((basic * formula.hraPercent) / 100)
  const rows = formula.earnings.map((c) => {
    const amount = c.amount !== undefined
      ? c.amount
      : c.percentOfGross !== undefined
        ? Math.round((grossMonthly * c.percentOfGross) / 100)
        : c.percentOfBasic !== undefined
          ? Math.round((basic * c.percentOfBasic) / 100)
          : 0
    return { ...c, amount }
  })
  return { basic, hra, rows }
}

export function statutoryFlags(component: EarningComponent) {
  return {
    isTaxable: component.isTaxable,
    isPfEligible: component.isPfEligible,
    isEsiEligible: component.isEsiEligible,
  }
}
