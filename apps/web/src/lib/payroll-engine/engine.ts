import { asNum, round, ptFromSlabs } from "./components"
import { daysInMonth } from "./components"
import { annualSlabTax } from "./components"
import { computeSurcharge } from "./tax"
import type {
  SalaryComponentInput,
  StructureInput,
  StatutoryConfigs,
  Line,
  PayslipComputation,
} from "./components"

export { pickEffectiveRules, unworkedDaysForPeriod } from "./statutory"
export function computePayslip(input: StructureInput, rules: StatutoryConfigs): PayslipComputation {
  const period = typeof input.period === "string" && /^\d{4}-\d{2}$/.test(input.period) ? input.period : undefined
  if (input.period && !period) throw new Error(`Invalid payroll period: ${input.period}`)
  // A missing period used to fall back to a 30-day month with factor 1, i.e. no
  // LOP/joining proration at all — a silent overpayment. It is now required.
  if (!period) throw new Error("Payroll period is required (YYYY-MM): proration, days-in-month and February PT depend on it")
  const grossFull = Math.round(asNum(input.grossMonthly))
  // LOP days can be fractional (a half-day is 0.5, not 1)
  const lopDays = Math.max(0, asNum(input.lopDays))
  const dim = period ? daysInMonth(period) : 30
  const payableDays = Math.max(0, dim - lopDays)
  const factor = period ? payableDays / dim : 1
  // LOP proration: earnings scale by payable days (conveyance/medical included)
  const gross = factor < 1 ? Math.max(0, round(grossFull * factor)) : grossFull
  const scale = factor < 1 ? factor : 1

  // ---------- Earnings ----------
  const basic = Math.max(0, round((gross * asNum(input.basicPercent, 50)) / 100))
  const hra = Math.max(0, round((gross * asNum(input.hraPercent, 20)) / 100))
  const customEarnings = (input.components || []).filter((c) => c.type === "EARNING")
  // Round each line once so the stored line items and the gross-balancing
  // allowance always sum to the same integer total.
  const customEarningsRaw = customEarnings.reduce((s, c) => s + Math.max(0, Math.round(asNum(c.amount) * scale)), 0)
  // Defence for rows that bypass the API (seed, CSV import, legacy JSON): custom
  // earnings can never push total earnings above gross, otherwise the payslip
  // stops balancing and statutory wages exceed the structure. The cap is applied
  // to the LINE ITEMS, not just the total, or the printed payslip would still
  // show the unbounded amounts.
  const customEarningsCap = Math.max(0, gross - basic - hra)
  const customEarningsCapped = customEarningsRaw > customEarningsCap
  const customEarningsTotal = customEarningsCapped ? customEarningsCap : customEarningsRaw
  // Fixed allowances are part of gross — never let them push earnings above it.
  // Configurable per tenant (settings.payslipAllowances); the legacy values stay
  // as the documented fallback so existing structures compute identically.
  const conveyanceFull = Math.max(0, Math.round(asNum(input.allowances?.conveyance, 1600)))
  const medicalFull = Math.max(0, Math.round(asNum(input.allowances?.medical, 1250)))
  const fixedAllowanceFull = round(conveyanceFull + medicalFull)
  const fixedAllowanceEarned = round(fixedAllowanceFull * (factor < 1 ? factor : 1))
  const availableForAllowances = Math.max(0, gross - basic - hra - customEarningsTotal)
  const allowanceScale = fixedAllowanceEarned > availableForAllowances && fixedAllowanceEarned > 0
    ? availableForAllowances / fixedAllowanceEarned
    : 1
  const conveyance = Math.max(0, round(conveyanceFull * (factor < 1 ? factor : 1) * allowanceScale))
  const medical = Math.max(0, round(medicalFull * (factor < 1 ? factor : 1) * allowanceScale))
  const special = Math.max(0, gross - basic - hra - conveyance - medical - customEarningsTotal)

  const earnings: Line[] = [
    { name: "Basic Salary", amount: basic },
    { name: "House Rent Allowance", amount: hra },
    { name: "Conveyance Allowance", amount: conveyance },
    { name: "Medical Allowance", amount: medical },
    ...clampCustomLines(customEarnings, scale, customEarningsTotal),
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
  const ptState = (typeof input.ptState === "string" && input.ptState.trim()
    ? input.ptState.trim()
    : typeof ptCfg.state === "string"
      ? ptCfg.state
      : "").toUpperCase()
  const ptSlabsByState = ptCfg.slabsByState as Record<string, Array<{ min?: number; max?: number; amount?: number }>> | undefined
  const ptSlabs = (ptState && ptSlabsByState?.[ptState]) || (ptCfg.slabs as never[]) || []
  let pt = ptEnabled ? ptFromSlabs(gross, ptSlabs) : 0
  const ptFebruaryByState = ptCfg.februaryAmountByState as Record<string, number> | undefined
  const februaryAmount = (ptState && ptFebruaryByState?.[ptState] != null) ? ptFebruaryByState[ptState] : ptCfg.februaryAmount
  if (ptEnabled && isFebruary && februaryAmount != null && pt > 0) pt = asNum(februaryAmount, pt)
  // Annual constitutional cap (₹2,500): stop deducting once the year's PT is paid.
  const ptAnnualCap = asNum(ptCfg.annualCap, 0)
  const ytdPt = Math.max(0, asNum(input.ytdPt, 0))
  if (ptEnabled && ptAnnualCap > 0) pt = Math.max(0, Math.min(pt, ptAnnualCap - ytdPt))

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
  // Tax regime is PER EMPLOYEE. The tenant rule's `regime` key is not consulted:
  // every employee row carries NEW or OLD, so the setting could never take effect
  // and only misled admins.
  const regime = input.taxRegime === "OLD" ? "OLD" : "NEW"
  const monthsRemaining = Math.max(1, Math.min(12, asNum(input.monthsRemaining, 12)))
  const annualGross = Math.max(0, asNum(input.ytdGross, 0)) + gross + grossFull * (monthsRemaining - 1)
  const stdDeduction = regime === "OLD"
    ? asNum(tdsCfg.standardDeductionOld, 50000)
    : asNum(tdsCfg.standardDeduction, 75000)
  let annualTaxable: number
  // Employee-declared annual deductions (OLD regime only). Each item is clamped
  // to its statutory/config cap so an inflated declaration cannot go unchecked.
  const decl = input.declarations || {}
  const declAnnual = (key: keyof NonNullable<StructureInput["declarations"]>): number =>
    Math.max(0, Math.round(asNum(decl[key])))
  const declared = {
    section80C: declAnnual("section80C"),
    section80CCD1B: declAnnual("section80CCD1B"),
    section80D: declAnnual("section80D"),
    homeLoanInterest: declAnnual("homeLoanInterest"),
    hraExemption: declAnnual("hraExemption"),
  }
  if (regime === "OLD") {
    // OLD regime: chapter VI-A deductions (80C incl. employee EPF, 80CCD(1B),
    // 80D, home-loan interest §24(b), declared HRA exemption).
    const d80c = tdsCfg.deduction80C as Record<string, unknown> | undefined
    const cap80c = asNum(d80c?.cap, 150000)
    const includeEPF = d80c?.includeEPf !== undefined ? d80c.includeEPf !== false : d80c?.includeEPF !== false
    const epfAnnual = includeEPF ? epf * 12 : 0
    const total80c = Math.min(cap80c, epfAnnual + declared.section80C)
    const cap80ccd1b = asNum((tdsCfg.deduction80CCD1B as Record<string, unknown> | undefined)?.cap, 50000)
    const nps1b = Math.min(cap80ccd1b, declared.section80CCD1B)
    const hliCap = asNum(tdsCfg.homeLoanInterestCap, 200000)
    const homeLoan = Math.min(hliCap, declared.homeLoanInterest)
    const hraExempt = declared.hraExemption
    annualTaxable = Math.max(0, annualGross - stdDeduction - total80c - nps1b - declared.section80D - homeLoan - hraExempt)
  } else {
    // NEW regime: no chapter VI-A deductions — standard deduction only
    annualTaxable = Math.max(0, annualGross - stdDeduction)
  }
  // OLD regime has its own slab set; never tax OLD income on NEW slabs.
  const tdsSlabs = (regime === "OLD"
    ? (tdsCfg.slabsOld as never[]) || []
    : (tdsCfg.slabs as never[]) || [])
  const slabTax = annualSlabTax(annualTaxable, tdsSlabs)
  const surchargeSlabs = (regime === "OLD"
    ? (tdsCfg.surchargeSlabsOld as never[]) || (tdsCfg.surchargeSlabs as never[]) || []
    : (tdsCfg.surchargeSlabs as never[]) || [])
  const surchargeCalc = computeSurcharge(annualTaxable, surchargeSlabs, (x) => annualSlabTax(x, tdsSlabs))
  // Section 87A rebate (regime-specific caps, config-driven)
  const rebateCfg = (regime === "NEW" ? tdsCfg.rebate87A : tdsCfg.rebate87AOld) as Record<string, unknown> | undefined
  const rebateMaxIncome = asNum(rebateCfg?.maxIncome, regime === "NEW" ? 1200000 : 500000)
  const rebateMaxAmount = asNum(rebateCfg?.maxAmount, regime === "NEW" ? 60000 : 12500)
  const rebateEligible = annualTaxable > 0 && annualTaxable <= rebateMaxIncome
  const taxBeforeRebate = slabTax + surchargeCalc.surcharge
  const rebate = rebateEligible ? Math.min(taxBeforeRebate, rebateMaxAmount) : 0
  let taxAfterRebate = Math.max(0, taxBeforeRebate - rebate)
  // §87A marginal relief (new regime): tax on income just above the rebate
  // ceiling cannot exceed the income above that ceiling. Without this, a small
  // raise over ₹12L produces a large, incorrect jump in monthly TDS.
  let marginal87A = 0
  if (regime === "NEW" && tdsEnabled && !rebateEligible && rebateMaxIncome > 0 && annualTaxable > rebateMaxIncome) {
    const cap = Math.max(0, annualTaxable - rebateMaxIncome)
    if (taxAfterRebate > cap) {
      marginal87A = taxAfterRebate - cap
      taxAfterRebate = cap
    }
  }
  const cessRate = asNum(tdsCfg.cessRate, 4)
  const cess = round((taxAfterRebate * cessRate) / 100)
  const annualTax = taxAfterRebate + cess
  // Cumulative method: deduct the balance of the year's projected tax over the
  // months that remain, net of what was already deducted (YTD from paid runs).
  const ytdTds = Math.max(0, asNum(input.ytdTds, 0))
  const tds = tdsEnabled ? Math.max(0, round((annualTax - ytdTds) / monthsRemaining)) : 0

  const customDeductions = (input.components || []).filter((c) => c.type === "DEDUCTION")

  const deductions: Line[] = []
  if (epf > 0) deductions.push({ name: "Provident Fund (EPF)", amount: epf })
  if (esi > 0) deductions.push({ name: "ESIC", amount: esi })
  if (pt > 0) deductions.push({ name: "Professional Tax", amount: pt })
  if (lwfEmployee > 0) deductions.push({ name: "Labour Welfare Fund", amount: lwfEmployee })
  if (tds > 0) deductions.push({ name: "Income Tax (TDS)", amount: tds })
  for (const c of customDeductions) deductions.push({ name: c.name, amount: Math.max(0, Math.round(asNum(c.amount) * scale)) })
  const totalDeductions = deductions.reduce((s, d) => s + d.amount, 0)
  if (totalDeductions > totalEarnings) throw new Error("Payroll deductions exceed earnings for the period")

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
      PT: { enabled: ptEnabled, state: ptState || null, amount: pt, annualCap: ptAnnualCap || null, ytdPt, februaryApplied: isFebruary && pt > 0 && februaryAmount != null },
      LWF: { enabled: lwfEnabled, employeeAmount: lwfEmployee, employerAmount: lwfEmployer, frequency: lwfCfg.frequency ?? null },
      GRATUITY: { enabled: gratuityEnabled, rate: gratuityRate, provision: gratuityProvision },
      TDS: {
        enabled: tdsEnabled, regime, annualGross, standardDeduction: stdDeduction, annualTaxable,
        declaredDeductions: regime === "OLD" && input.declarations ? declared : null,
        slabTax: round(slabTax), surcharge: surchargeCalc.surcharge, surchargeRate: surchargeCalc.rate, marginalRelief: surchargeCalc.relief,
        rebate87A: round(rebate), marginalRelief87A: round(marginal87A), ytdTds,
        cess: cess, cessRate, annualTax: round(annualTax), monthly: tds,
      },
      employerCost,
    },
  }
}

/**
 * Scales custom earning lines down to a hard cap, keeping the printed lines
 * equal to the computed total. The last line absorbs the rounding remainder so
 * the payslip always balances to the rupee.
 */
function clampCustomLines(components: SalaryComponentInput[], scale: number, cap: number): Line[] {
  const raw = components.map((c) => ({ name: c.name, amount: Math.max(0, Math.round(asNum(c.amount) * scale)) }))
  const total = raw.reduce((sum, line) => sum + line.amount, 0)
  if (total <= cap || total === 0) return raw
  let remaining = cap
  return raw.map((line, index) => {
    const isLast = index === raw.length - 1
    const amount = isLast ? Math.max(0, remaining) : Math.min(line.amount, Math.max(0, Math.floor((line.amount * cap) / total)))
    remaining -= amount
    return { name: line.name, amount }
  })
}
