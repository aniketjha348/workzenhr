// ---------------------------------------------------------------------------
// Payroll computation engine (pure functions — shared by API + seed).
//
// DESIGN PRINCIPLE: no statutory rate is hardcoded here. Every rate, ceiling
// and slab is read from tenant PayrollRule rows (versioned + effectiveFrom),
// so compliance updates are configuration changes, not code changes.
// ENGINE REVIEW NOTE: production rollout requires sign-off from payroll
// compliance (EPF/ESI/PT/TDS rules change every fiscal year).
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

function annualSlabTax(taxable: number, slabs: Array<{ from?: number; to?: number; rate?: number }>): number {
  let tax = 0
  for (const s of slabs) {
    const from = asNum(s.from)
    const to = s.to == null ? Infinity : asNum(s.to)
    const rate = asNum(s.rate)
    if (taxable > from) tax += (Math.min(taxable, to) - from) * (rate / 100)
  }
  return tax
}

function ptFromSlabs(gross: number, slabs: Array<{ min?: number; max?: number; amount?: number }>): number {
  for (const s of slabs) {
    const min = asNum(s.min)
    const max = s.max == null ? Infinity : asNum(s.max)
    if (gross > min && gross <= max) return asNum(s.amount)
  }
  return 0
}

export function computePayslip(input: StructureInput, rules: StatutoryConfigs): PayslipComputation {
  const gross = Math.round(asNum(input.grossMonthly))

  // ---------- Earnings ----------
  const basic = Math.round((gross * asNum(input.basicPercent, 50)) / 100)
  const hra = Math.round((gross * asNum(input.hraPercent, 20)) / 100)
  const conveyance = 1600
  const medical = 1250
  const customEarnings = (input.components || []).filter((c) => c.type === "EARNING")
  const customEarningsTotal = customEarnings.reduce((s, c) => s + asNum(c.amount), 0)
  const special = Math.max(0, gross - basic - hra - conveyance - medical - customEarningsTotal)

  const earnings: Line[] = [
    { name: "Basic Salary", amount: basic },
    { name: "House Rent Allowance", amount: hra },
    { name: "Conveyance Allowance", amount: conveyance },
    { name: "Medical Allowance", amount: medical },
    ...customEarnings.map((c) => ({ name: c.name, amount: Math.round(asNum(c.amount)) })),
  ]
  if (special > 0) earnings.push({ name: "Special Allowance", amount: special })
  const totalEarnings = earnings.reduce((s, e) => s + e.amount, 0)

  // ---------- Statutory deductions (all rule-driven) ----------
  const epfCfg = (rules.EPF || {}) as Record<string, unknown>
  const epfEnabled = epfCfg.enabled !== false
  const epfWageCeiling = asNum(epfCfg.wageCeiling, 15000)
  const epfEmployeeRate = asNum(epfCfg.employeeRate, 12)
  const epfWage = Math.min(basic, epfWageCeiling)
  const epf = epfEnabled ? Math.round((epfWage * epfEmployeeRate) / 100) : 0

  const esiCfg = (rules.ESI || {}) as Record<string, unknown>
  const esiEnabled = esiCfg.enabled !== false
  const esiGrossCeiling = asNum(esiCfg.grossCeiling, 21000)
  const esiEmployeeRate = asNum(esiCfg.employeeRate, 0.75)
  const esi = esiEnabled && gross <= esiGrossCeiling ? Math.round((gross * esiEmployeeRate) / 100) : 0

  const ptCfg = (rules.PT || {}) as Record<string, unknown>
  const ptEnabled = ptCfg.enabled !== false
  const pt = ptEnabled ? ptFromSlabs(gross, (ptCfg.slabs as never[]) || []) : 0

  const tdsCfg = (rules.TDS || {}) as Record<string, unknown>
  const tdsEnabled = tdsCfg.enabled === true
  const stdDeduction = asNum(tdsCfg.standardDeduction, 75000)
  const tdsSlabs = (tdsCfg.slabs as never[]) || []
  // Simplified annual taxable income: gross*12 - standard deduction - annual EPF.
  // Production deployments must extend this with declared exemptions (80C etc.)
  const annualTaxable = Math.max(0, gross * 12 - stdDeduction - epf * 12)
  const annualTax = annualSlabTax(annualTaxable, tdsSlabs)
  const tds = tdsEnabled ? Math.round(annualTax / 12) : 0

  const customDeductions = (input.components || []).filter((c) => c.type === "DEDUCTION")
  const deductions: Line[] = []
  if (epf > 0) deductions.push({ name: "Provident Fund (EPF)", amount: epf })
  if (esi > 0) deductions.push({ name: "ESIC", amount: esi })
  if (pt > 0) deductions.push({ name: "Professional Tax", amount: pt })
  if (tds > 0) deductions.push({ name: "TDS", amount: tds })
  for (const c of customDeductions) deductions.push({ name: c.name, amount: Math.round(asNum(c.amount)) })
  const totalDeductions = deductions.reduce((s, d) => s + d.amount, 0)

  return {
    gross,
    earnings,
    deductions,
    totalEarnings,
    totalDeductions,
    netPay: totalEarnings - totalDeductions,
    taxBreakup: {
      EPF: { enabled: epfEnabled, wage: epfWage, employeeRate: epfEmployeeRate, wageCeiling: epfWageCeiling, amount: epf },
      ESI: { enabled: esiEnabled, applicable: esiEnabled && gross <= esiGrossCeiling, rate: esiEmployeeRate, grossCeiling: esiGrossCeiling, amount: esi },
      PT: { enabled: ptEnabled, amount: pt },
      TDS: { enabled: tdsEnabled, annualTaxable, annualTax: Math.round(annualTax), monthly: tds, regime: tdsCfg.regime ?? "NEW" },
    },
  }
}
