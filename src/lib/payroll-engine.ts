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
  /** Payroll period "YYYY-MM" — enables days-in-month proration + PT February. */
  period?: string
  /** Loss-of-pay days in the period (attendance-driven). Prorates earnings. */
  lopDays?: number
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
  return Math.round(n)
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

function ptFromSlabs(earned: number, slabs: Array<{ min?: number; max?: number; amount?: number }>): number {
  for (const s of slabs) {
    const min = asNum(s.min)
    const max = s.max == null ? Infinity : asNum(s.max)
    if (earned > min && earned <= max) return asNum(s.amount)
  }
  return 0
}

// ---------------------------------------------------------------------------
// Surcharge with marginal relief (config-driven thresholds; used by TDS).
// ---------------------------------------------------------------------------
function computeSurcharge(
  taxable: number,
  slabs: Array<{ from?: number; rate?: number }>,
  slabTaxFn: (x: number) => number,
): { rate: number; surcharge: number; relief: number } {
  let applicable: { from: number; rate: number } | null = null
  for (const s of slabs) {
    const from = asNum(s.from)
    if (taxable > from) applicable = { from, rate: asNum(s.rate) }
  }
  if (!applicable) return { rate: 0, surcharge: 0, relief: 0 }
  const baseTax = slabTaxFn(taxable)
  const rawSurcharge = (baseTax * applicable.rate) / 100
  const taxAtThreshold = slabTaxFn(applicable.from)
  // Marginal relief: income above the threshold must not be eaten entirely by surcharge
  const capped = Math.min(baseTax + rawSurcharge, taxAtThreshold + (taxable - applicable.from))
  const surcharge = Math.max(0, Math.min(rawSurcharge, capped - baseTax))
  const relief = Math.max(0, rawSurcharge - surcharge)
  return { rate: applicable.rate, surcharge: round(surcharge), relief: round(relief) }
}

function daysInMonth(period: string): number {
  const m = /^(\d{4})-(\d{2})$/.exec(period)
  if (!m) return 30
  return new Date(Number(m[1]), Number(m[2]), 0).getDate()
}

// ---------------------------------------------------------------------------
// Effective-dated rule selection — the rule set in force on a period.
// Rows are PayrollRule records; the winner per key is the one with the
// latest effectiveFrom <= period start (ties broken by higher version).
// ---------------------------------------------------------------------------

export interface RuleRowLike {
  key: string
  version: number
  effectiveFrom: string // YYYY-MM-DD
  isActive: boolean
  config: string // JSON
}

export function pickEffectiveRules(rows: RuleRowLike[], period: string): { map: StatutoryConfigs; stamps: Record<string, { version: number; effectiveFrom: string }> } {
  const periodStart = `${period}-01`
  const map: StatutoryConfigs = {}
  const stamps: Record<string, { version: number; effectiveFrom: string }> = {}
  for (const r of rows) {
    if (!r.isActive || r.effectiveFrom > periodStart) continue
    const prev = stamps[r.key]
    if (!prev || r.effectiveFrom > prev.effectiveFrom || (r.effectiveFrom === prev.effectiveFrom && r.version > prev.version)) {
      try {
        map[r.key] = JSON.parse(r.config)
      } catch {
        continue
      }
      stamps[r.key] = { version: r.version, effectiveFrom: r.effectiveFrom }
    }
  }
  return { map, stamps }
}

/**
 * Days of a period an employee was NOT on payroll due to joining mid-month
 * (or exit). Joining/exit day itself counts as worked. Returns the number of
 * unworked days; the caller folds these into lopDays.
 */
export function unworkedDaysForPeriod(period: string, joiningDate?: string | null, exitDate?: string | null): number {
  const dim = daysInMonth(period)
  const start = `${period}-01`
  const end = `${period}-${String(dim).padStart(2, "0")}`
  let days = 0
  if (joiningDate) {
    if (joiningDate > end) return dim // joined after the period — skip the employee entirely
    if (joiningDate > start) days += Math.min(dim, Number(joiningDate.slice(8, 10)) - 1)
  }
  if (exitDate) {
    if (exitDate < start) return dim // exited before the period — skip the employee entirely
    if (exitDate >= start && exitDate <= end) days += dim - Number(exitDate.slice(8, 10))
  }
  return Math.min(dim, Math.max(0, days))
}

// ---------------------------------------------------------------------------
// Payslip computation
// ---------------------------------------------------------------------------

export function computePayslip(input: StructureInput, rules: StatutoryConfigs): PayslipComputation {
  const period = typeof input.period === "string" && /^\d{4}-\d{2}$/.test(input.period) ? input.period : undefined
  const grossFull = Math.round(asNum(input.grossMonthly))
  const lopDays = Math.max(0, Math.round(asNum(input.lopDays)))
  const dim = period ? daysInMonth(period) : 30
  const payableDays = Math.max(0, dim - lopDays)
  const factor = period ? payableDays / dim : 1
  // LOP proration: earnings scale by payable days (conveyance/medical included)
  const gross = factor < 1 ? Math.max(0, round(grossFull * factor)) : grossFull

  // ---------- Earnings ----------
  const basic = Math.max(0, round((gross * asNum(input.basicPercent, 50)) / 100))
  const hra = Math.max(0, round((gross * asNum(input.hraPercent, 20)) / 100))
  const conveyance = round(1600 * (factor < 1 ? factor : 1))
  const medical = round(1250 * (factor < 1 ? factor : 1))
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
  // EPF — employee contribution on capped statutory wage
  const epfCfg = (rules.EPF || {}) as Record<string, unknown>
  const epfEnabled = epfCfg.enabled !== false
  const epfWageCeiling = asNum(epfCfg.wageCeiling, 15000)
  const epfEmployeeRate = asNum(epfCfg.employeeRate, 12)
  const epfWage = Math.min(basic, epfWageCeiling)
  const epf = epfEnabled ? round((epfWage * epfEmployeeRate) / 100) : 0
  // EPF — employer split (EPS / EPF / EDLI / admin) as employer cost
  const epsRate = asNum(epfCfg.epsRate, 8.33)
  const epsCeiling = asNum(epfCfg.epsCeiling, 15000)
  const employerRate = asNum(epfCfg.employerRate, 12)
  const edliRate = asNum(epfCfg.edliRate, 0.5)
  const adminRate = asNum(epfCfg.adminRate, 0.5)
  const epsWage = Math.min(epfWage, epsCeiling)
  const employerEps = epfEnabled ? round((epsWage * epsRate) / 100) : 0
  const employerEpfTotal = epfEnabled ? round((epfWage * employerRate) / 100) : 0
  const employerEpf = Math.max(0, employerEpfTotal - employerEps)
  const employerEdli = epfEnabled ? round((epfWage * edliRate) / 100) : 0
  const employerAdmin = epfEnabled ? round((epfWage * adminRate) / 100) : 0

  // ESI — eligibility on the FULL monthly wage (statutory), contribution on earned wages
  const esiCfg = (rules.ESI || {}) as Record<string, unknown>
  const esiEnabled = esiCfg.enabled !== false
  const esiGrossCeiling = asNum(esiCfg.grossCeiling, 21000)
  const esiEmployeeRate = asNum(esiCfg.employeeRate, 0.75)
  const esiEmployerRate = asNum(esiCfg.employerRate, 3.25)
  const esiApplicable = esiEnabled && grossFull > 0 && grossFull <= esiGrossCeiling
  const esi = esiApplicable ? round((gross * esiEmployeeRate) / 100) : 0
  const esiEmployer = esiApplicable ? round((gross * esiEmployerRate) / 100) : 0

  // PT — state slabs on earned gross; February override (e.g. Maharashtra ₹300)
  const ptCfg = (rules.PT || {}) as Record<string, unknown>
  const ptEnabled = ptCfg.enabled !== false
  const isFebruary = period ? period.endsWith("-02") : false
  let pt = ptEnabled ? ptFromSlabs(gross, (ptCfg.slabs as never[]) || []) : 0
  if (ptEnabled && isFebruary && ptCfg.februaryAmount != null && pt > 0) pt = asNum(ptCfg.februaryAmount, pt)

  // LWF — Labour Welfare Fund (state-wise flat amounts; frequency noted in config)
  const lwfCfg = (rules.LWF || {}) as Record<string, unknown>
  const lwfEnabled = lwfCfg.enabled === true
  const lwfEmployee = lwfEnabled ? round(asNum(lwfCfg.employeeAmount, 0)) : 0
  const lwfEmployer = lwfEnabled ? round(asNum(lwfCfg.employerAmount, 0)) : 0

  // Gratuity — monthly provisioning (15/26 of basic per year of service ⇒ 4.81% of basic)
  const gratCfg = (rules.GRATUITY || {}) as Record<string, unknown>
  const gratuityEnabled = gratCfg.enabled === true
  const gratuityRate = asNum(gratCfg.rate, 4.81)
  const gratuityProvision = gratuityEnabled ? round((basic * gratuityRate) / 100) : 0

  // TDS — regime-aware annual projection on the current monthly run-rate
  const tdsCfg = (rules.TDS || {}) as Record<string, unknown>
  const tdsEnabled = tdsCfg.enabled === true
  const regime = tdsCfg.regime === "OLD" ? "OLD" : "NEW"
  const annualGross = gross * 12
  const stdDeduction = asNum(tdsCfg.standardDeduction, 75000)
  let annualTaxable: number
  if (regime === "OLD") {
    // OLD regime: 80C-style deduction up to a cap (employee EPF qualifies)
    const d80c = tdsCfg.deduction80C as Record<string, unknown> | undefined
    const cap80c = asNum(d80c?.cap, 150000)
    const includeEPF = d80c?.includeEPf !== undefined ? d80c.includeEPf !== false : d80c?.includeEPF !== false
    const epfAnnual = includeEPF ? epf * 12 : 0
    annualTaxable = Math.max(0, annualGross - stdDeduction - Math.min(cap80c, epfAnnual))
  } else {
    // NEW regime: no chapter VI-A deductions — standard deduction only
    annualTaxable = Math.max(0, annualGross - stdDeduction)
  }
  const tdsSlabs = (tdsCfg.slabs as never[]) || []
  const slabTax = annualSlabTax(annualTaxable, tdsSlabs)
  const surchargeSlabs = (tdsCfg.surchargeSlabs as never[]) || []
  const surchargeCalc = computeSurcharge(annualTaxable, surchargeSlabs, (x) => annualSlabTax(x, tdsSlabs))
  // Section 87A rebate (regime-specific caps, config-driven)
  const rebateCfg = (regime === "NEW" ? tdsCfg.rebate87A : tdsCfg.rebate87AOld) as Record<string, unknown> | undefined
  const rebateMaxIncome = asNum(rebateCfg?.maxIncome, regime === "NEW" ? 1200000 : 500000)
  const rebateMaxAmount = asNum(rebateCfg?.maxAmount, regime === "NEW" ? 60000 : 12500)
  const rebateEligible = annualTaxable > 0 && annualTaxable <= rebateMaxIncome
  const rebate = rebateEligible ? Math.min(slabTax + surchargeCalc.surcharge, rebateMaxAmount) : 0
  const taxAfterRebate = Math.max(0, slabTax + surchargeCalc.surcharge - rebate)
  const cessRate = asNum(tdsCfg.cessRate, 4)
  const cess = round((taxAfterRebate * cessRate) / 100)
  const annualTax = taxAfterRebate + cess
  const tds = tdsEnabled ? round(annualTax / 12) : 0

  const customDeductions = (input.components || []).filter((c) => c.type === "DEDUCTION")
  const deductions: Line[] = []
  if (epf > 0) deductions.push({ name: "Provident Fund (EPF)", amount: epf })
  if (esi > 0) deductions.push({ name: "ESIC", amount: esi })
  if (pt > 0) deductions.push({ name: "Professional Tax", amount: pt })
  if (lwfEmployee > 0) deductions.push({ name: "Labour Welfare Fund", amount: lwfEmployee })
  if (tds > 0) deductions.push({ name: "Income Tax (TDS)", amount: tds })
  for (const c of customDeductions) deductions.push({ name: c.name, amount: Math.round(asNum(c.amount)) })
  const totalDeductions = deductions.reduce((s, d) => s + d.amount, 0)

  const employerCost = {
    epf: employerEpfTotal + employerEdli + employerAdmin,
    esi: esiEmployer,
    gratuity: gratuityProvision,
    lwf: lwfEmployer,
    total: employerEpfTotal + employerEdli + employerAdmin + esiEmployer + gratuityProvision + lwfEmployer,
  }

  return {
    gross,
    earnings,
    deductions,
    totalEarnings,
    totalDeductions,
    netPay: totalEarnings - totalDeductions,
    taxBreakup: {
      period: period ?? null,
      lopDays,
      payableDays: period ? payableDays : null,
      daysInPeriod: period ? dim : null,
      grossFull,
      grossEarned: gross,
      EPF: {
        enabled: epfEnabled, wage: epfWage, employeeRate: epfEmployeeRate, wageCeiling: epfWageCeiling, amount: epf,
        employer: { eps: employerEps, epf: employerEpf, edli: employerEdli, admin: employerAdmin, total: employerEpfTotal + employerEdli + employerAdmin },
      },
      ESI: {
        enabled: esiEnabled, applicable: esiApplicable, rate: esiEmployeeRate, grossCeiling: esiGrossCeiling, amount: esi,
        employerRate: esiEmployerRate, employerAmount: esiEmployer,
      },
      PT: { enabled: ptEnabled, state: ptCfg.state ?? null, amount: pt, februaryApplied: isFebruary && pt > 0 && ptCfg.februaryAmount != null },
      LWF: { enabled: lwfEnabled, employeeAmount: lwfEmployee, employerAmount: lwfEmployer, frequency: lwfCfg.frequency ?? null },
      GRATUITY: { enabled: gratuityEnabled, rate: gratuityRate, provision: gratuityProvision },
      TDS: {
        enabled: tdsEnabled, regime, annualGross, standardDeduction: stdDeduction, annualTaxable,
        slabTax: round(slabTax), surcharge: surchargeCalc.surcharge, surchargeRate: surchargeCalc.rate, marginalRelief: surchargeCalc.relief,
        rebate87A: round(rebate), cess: cess, cessRate, annualTax: round(annualTax), monthly: tds,
      },
      employerCost,
    },
  }
}
