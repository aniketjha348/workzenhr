// Payroll-engine shared types and leaf helpers (split from payroll-engine.ts).

export interface SalaryInput {
  basicMonthly: number;
  hraMonthly: number;
  otherAllowancesMonthly: number;
  variablePayMonthly: number;
}

export interface PayslipComputation {
  workingDays: number;
  paidDays: number;
  lopDays: number;
  basic: number;
  hra: number;
  allowances: number;
  variablePay: number;
  gross: number;
  pfEmployee: number;
  esiEmployee: number;
  tds: number;
  professionalTax: number;
  /** LWF employee share (flat monthly config amount, NO proration in v1).
   *  Optional so manual PayslipComputation fixtures stay valid;
   *  computePayslip always returns it (0 when LWF is disabled/absent). */
  lwf?: number;
  /** LWF employer share (employerCost only, never deducted from net).
   *  Optional for the same reason; computePayslip always returns it. */
  lwfEmployer?: number;
  otherDeductions: number;
  totalDeductions: number;
  net: number;
  employerPf: number;
  employerEsi: number;
  /** Wage bases the statutory contributions were computed on (0 when the scheme does not apply). */
  pfWages: number;
  /** EPS wage base: PF wages capped at the statutory ceiling (the only cap). */
  epsWages: number;
  esiWages: number;
  /** EDLI employer contribution (0.5% of capped PF wages, i.e. epsWages). */
  edli: number;
  gratuityProvision: number;
  statutoryBonus: number;
  /** Prorated EMPLOYER_CONTRIBUTION component lines (component mode only;
   *  0/absent in legacy mode). Included in summarized employerCost, never
   *  deducted from net. Optional so manual PayslipComputation fixtures stay
   *  valid; computePayslip always returns it. */
  employerContributions?: number;
}

export const round = (n: number) => Math.round(n);

// Earnings/deductions inputs are clamped at zero: a negative salary component
// or negative "other deduction" (bad master data / API abuse) must never
// invent a negative gross or inflate net pay. Non-finite inputs become 0.
export const nonNeg = (n: number) => (Number.isFinite(n) ? Math.max(0, n) : 0);

// EDLI (Employees' Deposit Linked Insurance) is fixed at 0.5% of capped PF
// wages by the EPF Act and has no tenant-configurable rate in PayrollRuleConfig.
export const EDLI_RATE = 0.005;
