// Compliance verification for the Indian payroll engine (FY 2026-27 defaults).
// These tests pin the statutory positions the product ships with: EPF/ESI
// ceilings, PT state slabs (incl. Maharashtra February), NEW/OLD regime TDS,
// §87A rebate, surcharge marginal relief, and fractional LOP proration.
import { describe, expect, test } from "bun:test"
import { computePayslip, pickEffectiveRules, unworkedDaysForPeriod } from "../src/lib/payroll-engine"
import type { RuleRowLike } from "../src/lib/payroll-engine"
import { STATUTORY_FY2026_27, STATUTORY_FY2025_26 } from "../src/lib/statutory-defaults"
import type { StatutoryConfigs, StructureInput } from "../src/lib/payroll-engine/components"

function rulesFor(period: string, overrides: Record<string, Record<string, unknown>> = {}): StatutoryConfigs {
  // Mirror provisioning: the rule set in force on the period's start date.
  const defs = `${period}-01` >= "2026-04-01" ? STATUTORY_FY2026_27 : STATUTORY_FY2025_26
  const rows: RuleRowLike[] = defs.map((r) => ({
    key: r.key, version: r.version, effectiveFrom: r.effectiveFrom, isActive: true, config: JSON.stringify(r.config),
  }))
  const { map } = pickEffectiveRules(rows, period)
  for (const [k, v] of Object.entries(overrides)) map[k] = { ...(map[k] || {}), ...v }
  return map
}

function structure(partial: Partial<StructureInput> = {}): StructureInput {
  return { grossMonthly: 50000, basicPercent: 50, hraPercent: 20, components: [], period: "2026-11", ...partial }
}

const tds = (r: ReturnType<typeof computePayslip>) => r.taxBreakup.TDS as Record<string, number | string>
const pt = (r: ReturnType<typeof computePayslip>) => r.taxBreakup.PT as Record<string, unknown>
const epf = (r: ReturnType<typeof computePayslip>) => r.taxBreakup.EPF as Record<string, unknown>
const esi = (r: ReturnType<typeof computePayslip>) => r.taxBreakup.ESI as Record<string, unknown>

describe("LOP proration", () => {
  test("a half-day LOP is 0.5 day, not rounded to a full day", () => {
    const r = computePayslip(structure({ grossMonthly: 30000, lopDays: 0.5 }), rulesFor("2026-11"))
    // November has 30 days: 29.5/30 × 30000 = 29500 (rounding to 1 day would give 29000)
    expect(r.gross).toBe(29500)
    expect((r.taxBreakup as Record<string, unknown>).lopDays).toBe(0.5)
  })

  test("full-month LOP zeroes earnings and deductions", () => {
    const r = computePayslip(structure({ lopDays: 30 }), rulesFor("2026-11"))
    expect(r.gross).toBe(0)
    expect(r.netPay).toBe(0)
    expect(r.totalDeductions).toBe(0)
  })

  test("earnings always sum to earned gross (special allowance balances)", () => {
    const r = computePayslip(structure({ grossMonthly: 87500, lopDays: 3.5 }), rulesFor("2026-11"))
    expect(r.totalEarnings).toBe(r.gross)
    expect(r.netPay).toBe(r.totalEarnings - r.totalDeductions)
  })

  test("fractional custom earnings keep line items and totals integer-consistent", () => {
    const r = computePayslip(structure({
      grossMonthly: 10000,
      lopDays: 1,
      components: [{ name: "Bonus", type: "EARNING", amount: 100 }],
    }), rulesFor("2026-11"))
    expect(Number.isInteger(r.totalEarnings)).toBe(true)
    expect(r.earnings.reduce((sum, line) => sum + line.amount, 0)).toBe(r.totalEarnings)
    expect(r.earnings.find((line) => line.name === "Bonus")?.amount).toBe(97)
  })

  test("mid-month joiner counts only unworked days before joining", () => {
    expect(unworkedDaysForPeriod("2026-11", "2026-11-15", null)).toBe(14)
    expect(unworkedDaysForPeriod("2026-11", null, "2026-11-10")).toBe(20)
    expect(unworkedDaysForPeriod("2026-11", "2026-12-05", null)).toBe(30) // joined after period
    expect(unworkedDaysForPeriod("2026-11", null, "2026-10-20")).toBe(30) // exited before period
  })
})

describe("EPF", () => {
  test("employee 12% on wage capped at ₹15,000 (pre-Oct 2026 ceiling)", () => {
    const r = computePayslip(structure({ grossMonthly: 50000 }), rulesFor("2026-08")) // basic 25000
    expect(epf(r).amount).toBe(1800)
    expect(epf(r).wage).toBe(15000)
  })

  test("wage ceiling is ₹25,000 from Oct 2026 (EPFO notification, 17 Sep 2026)", () => {
    const r = computePayslip(structure({ grossMonthly: 50000 }), rulesFor("2026-11")) // basic 25000
    expect(epf(r).wage).toBe(25000)
    expect(epf(r).amount).toBe(3000) // 12% × 25000
  })

  test("employer split: EPS 8.33%, EDLI 0.5%, admin 0.5%, remainder EPF", () => {
    const r = computePayslip(structure({ grossMonthly: 50000 }), rulesFor("2026-08"))
    const employer = epf(r).employer as Record<string, number>
    expect(employer.eps).toBe(1250) // 8.33% × 15000 = 1249.5 → 1250
    expect(employer.edli).toBe(75)
    expect(employer.admin).toBe(75)
    expect(employer.total).toBe(1950) // 1800 + 75 + 75
  })

  test("below-ceiling basic contributes on actual basic", () => {
    const r = computePayslip(structure({ grossMonthly: 20000 }), rulesFor("2026-11")) // basic 10000
    expect(epf(r).amount).toBe(1200)
  })
})

describe("ESI", () => {
  test("eligible at ₹21,000 gross: 0.75% employee / 3.25% employer", () => {
    const r = computePayslip(structure({ grossMonthly: 21000 }), rulesFor("2026-11"))
    expect(esi(r).applicable).toBe(true)
    expect(esi(r).amount).toBe(158) // 21000 × 0.75% = 157.5 → 158
    expect(esi(r).employerAmount).toBe(683) // 21000 × 3.25% = 682.5 → 683
  })

  test("₹1 above the ceiling is not eligible", () => {
    const r = computePayslip(structure({ grossMonthly: 21001 }), rulesFor("2026-11"))
    expect(esi(r).applicable).toBe(false)
    expect(esi(r).amount).toBe(0)
  })

  test("eligibility uses FULL wage, contribution uses earned wage after LOP", () => {
    const r = computePayslip(structure({ grossMonthly: 21000, lopDays: 10 }), rulesFor("2026-11"))
    expect(esi(r).applicable).toBe(true)
    expect(r.gross).toBe(14000) // 20/30 × 21000
    expect(esi(r).amount).toBe(105) // 14000 × 0.75%
  })
})

describe("Professional Tax (state slabs)", () => {
  test("Karnataka: ≤₹25,000 nil, above ₹200", () => {
    expect(pt(computePayslip(structure({ grossMonthly: 25000 }), rulesFor("2026-11"))).amount).toBe(0)
    expect(pt(computePayslip(structure({ grossMonthly: 25001 }), rulesFor("2026-11"))).amount).toBe(200)
  })

  test("Maharashtra: ₹7,501–10,000 → ₹175; above ₹10,000 → ₹200", () => {
    const rules = rulesFor("2026-11", { PT: { state: "MH" } })
    expect(pt(computePayslip(structure({ grossMonthly: 8000 }), rules)).amount).toBe(175)
    expect(pt(computePayslip(structure({ grossMonthly: 30000 }), rules)).amount).toBe(200)
  })

  test("Maharashtra February override is ₹300", () => {
    const rules = rulesFor("2026-02", { PT: { state: "MH" } })
    expect(pt(computePayslip(structure({ grossMonthly: 30000, period: "2026-02" }), rules)).amount).toBe(300)
  })

  test("West Bengal mid slab: ₹25,001–40,000 → ₹150", () => {
    const rules = rulesFor("2026-11", { PT: { state: "WB" } })
    expect(pt(computePayslip(structure({ grossMonthly: 30000 }), rules)).amount).toBe(150)
  })

  test("per-employee state overrides the tenant default", () => {
    const r = computePayslip(structure({ grossMonthly: 30000, ptState: "WB" }), rulesFor("2026-11"))
    expect(pt(r).state).toBe("WB")
    expect(pt(r).amount).toBe(150)
  })

  test("annual cap stops PT once the year's maximum is paid", () => {
    // Karnataka cap ₹2,500; ₹2,400 already deducted leaves ₹100 for the month.
    const rules = rulesFor("2026-11", { PT: { annualCap: 2500 } })
    const r = computePayslip(structure({ grossMonthly: 30000, ytdPt: 2400 }), rules)
    expect(pt(r).amount).toBe(100)
    const done = computePayslip(structure({ grossMonthly: 30000, ytdPt: 2500 }), rules)
    expect(pt(done).amount).toBe(0)
  })

  test("per-employee OLD regime overrides the tenant default", () => {
    const r = computePayslip(structure({ grossMonthly: 45000, taxRegime: "OLD" }), rulesFor("2026-11"))
    expect(tds(r).regime).toBe("OLD")
    expect(tds(r).standardDeduction).toBe(50000)
  })
})

describe("TDS — NEW regime (FY 2026-27)", () => {
  test("₹12L taxable income is fully rebated under §87A (zero TDS)", () => {
    // annual gross 12,75,000 − 75,000 standard deduction = 12,00,000 taxable
    const r = computePayslip(structure({ grossMonthly: 106250 }), rulesFor("2026-11"))
    expect(tds(r).annualTaxable).toBe(1200000)
    expect(tds(r).rebate87A).toBe(60000)
    expect(tds(r).monthly).toBe(0)
  })

  test("just above ₹12L taxable: §87A marginal relief caps tax at income above ₹12L", () => {
    // annual gross 13,20,000 − 75,000 = 12,45,000 taxable
    const r = computePayslip(structure({ grossMonthly: 110000 }), rulesFor("2026-11"))
    expect(tds(r).annualTaxable).toBe(1245000)
    expect(tds(r).rebate87A).toBe(0)
    // Slab tax 66,750 would exceed the ₹45,000 income above ₹12L: relief = 21,750.
    // Tax 45,000 + 4% cess 1,800 = 46,800 → monthly 3,900 (no relief would be 5,785).
    expect(tds(r).marginalRelief87A).toBe(21750)
    expect(tds(r).annualTax).toBe(46800)
    expect(tds(r).monthly).toBe(3900)
  })

  test("cumulative TDS deducts only the balance after YTD deductions", () => {
    // Same ₹12.45L projection: annual tax 46,800; ₹30,000 already deducted.
    const r = computePayslip(structure({ grossMonthly: 110000, ytdTds: 30000 }), rulesFor("2026-11"))
    expect(tds(r).ytdTds).toBe(30000)
    expect(tds(r).monthly).toBe(1400) // (46,800 − 30,000) / 12
  })

  test("surcharge marginal relief caps total tax at threshold + excess income", () => {
    // taxable 50,10,000 (just above the 50L surcharge threshold)
    const r = computePayslip(structure({ grossMonthly: 423750 }), rulesFor("2026-11"))
    expect(tds(r).annualTaxable).toBe(5010000)
    expect(tds(r).surchargeRate).toBe(10)
    // base tax 10,83,000; cap = tax(50L) 10,80,000 + excess 10,000 = 10,90,000
    // → surcharge limited to 7,000; relief = 1,08,300 − 7,000
    expect(tds(r).surcharge).toBe(7000)
    expect(tds(r).marginalRelief).toBe(101300)
  })
})

describe("TDS — OLD regime", () => {
  // Regime is an EMPLOYEE attribute (the tenant rule key is not consulted).
  const oldRules = () => rulesFor("2026-11")

  test("uses OLD slabs, ₹50k standard deduction and 80C (employee EPF)", () => {
    // gross 45,000 → basic 22,500 ≤ new ₹25k ceiling → EPF 2,700/mo.
    // annual 5,40,000 − 50,000 − 32,400 (EPF 2700×12) = 4,57,600
    const r = computePayslip(structure({ taxRegime: "OLD", grossMonthly: 45000 }), oldRules())
    expect(tds(r).regime).toBe("OLD")
    expect(tds(r).standardDeduction).toBe(50000)
    expect(tds(r).annualTaxable).toBe(457600)
    expect(tds(r).rebate87A).toBe(10380) // OLD §87A: up to ₹5L, max ₹12,500
    expect(tds(r).monthly).toBe(0)
  })

  test("OLD regime ₹12L-ish income is taxed on OLD slabs, never NEW slabs", () => {
    // gross 1,00,000 → basic 50,000 → EPF wage 25,000 (new ceiling) → EPF 3,000/mo.
    // annual 12,00,000 − 50,000 − 36,000 = 11,14,000 taxable
    const r = computePayslip(structure({ taxRegime: "OLD", grossMonthly: 100000 }), oldRules())
    expect(tds(r).annualTaxable).toBe(1114000)
    // OLD: 2.5–5L @5% = 12,500; 5–10L @20% = 1,00,000; 10–11.14L @30% = 34,200
    expect(tds(r).slabTax).toBe(146700)
    expect(tds(r).rebate87A).toBe(0)
    // cess 4% = 5,866.8 → annual 1,52,566.8 → monthly round(12,713.9) = 12,714
    expect(tds(r).monthly).toBe(12714)
  })

  test("NEW regime on the same income gives a different (lower) tax — proves slab sets differ", () => {
    const old = computePayslip(structure({ taxRegime: "OLD", grossMonthly: 100000 }), oldRules())
    const nw = computePayslip(structure({ taxRegime: "NEW", grossMonthly: 100000 }), rulesFor("2026-11"))
    expect(tds(nw).monthly).not.toBe(tds(old).monthly)
    expect(tds(nw).standardDeduction).toBe(75000)
  })
})

describe("rule versioning", () => {
  test("period picks the latest effective version; older periods keep v1", () => {
    const rows: RuleRowLike[] = [
      ...STATUTORY_FY2025_26.map((r) => ({ key: r.key, version: r.version, effectiveFrom: r.effectiveFrom, isActive: true, config: JSON.stringify(r.config) })),
      ...STATUTORY_FY2026_27.map((r) => ({ key: r.key, version: r.version, effectiveFrom: r.effectiveFrom, isActive: true, config: JSON.stringify(r.config) })),
    ]
    expect(pickEffectiveRules(rows, "2026-11").stamps.TDS.version).toBe(2)
    expect(pickEffectiveRules(rows, "2026-03").stamps.TDS.version).toBe(1)
    expect(pickEffectiveRules(rows, "2025-06").stamps.TDS.version).toBe(1)
  })

  test("inactive rules are ignored", () => {
    const rows: RuleRowLike[] = STATUTORY_FY2026_27.map((r) => ({ key: r.key, version: r.version, effectiveFrom: r.effectiveFrom, isActive: r.key !== "TDS", config: JSON.stringify(r.config) }))
    expect(pickEffectiveRules(rows, "2026-11").map.TDS).toBeUndefined()
  })
})

describe("gratuity provisioning", () => {
  test("4.81% of basic (15/26 ÷ 12)", () => {
    const r = computePayslip(structure({ grossMonthly: 50000 }), rulesFor("2026-11"))
    const g = r.taxBreakup.GRATUITY as Record<string, number>
    expect(g.provision).toBe(1203) // 25000 × 4.81% = 1202.5 → 1203
  })
})
