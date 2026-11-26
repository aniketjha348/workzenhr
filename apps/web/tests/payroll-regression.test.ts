import { describe, expect, test } from "bun:test"
import { computePayslip, daysInMonth, fiscalYearStart, monthsRemainingInFiscalYear, pickEffectiveRules } from "../src/lib/payroll-engine"
import { isoDateSchema, payrollPeriodSchema, statutoryConfigSchema } from "../src/lib/payroll-engine/validation"
import { STATUTORY_FY2025_26, STATUTORY_FY2026_27 } from "../src/lib/statutory-defaults"

const tds = STATUTORY_FY2026_27.find((rule) => rule.key === "TDS")!.config

describe("payroll input validation", () => {
  test("rejects impossible periods and dates", () => {
    expect(payrollPeriodSchema.safeParse("2026-99").success).toBe(false)
    expect(payrollPeriodSchema.safeParse("2026-13").success).toBe(false)
    expect(payrollPeriodSchema.safeParse("2026-11").success).toBe(true)
    expect(isoDateSchema.safeParse("2026-02-30").success).toBe(false)
    expect(isoDateSchema.safeParse("2026-11-24").success).toBe(true)
    expect(() => daysInMonth("2026-99")).toThrow("Invalid payroll period")
  })

  test("rejects negative rates and malformed slabs", () => {
    expect(statutoryConfigSchema.safeParse({ employeeRate: -1 }).success).toBe(false)
    expect(statutoryConfigSchema.safeParse({ slabs: [{ from: 100, to: 50, rate: 5 }] }).success).toBe(false)
    expect(statutoryConfigSchema.safeParse({ slabs: [{ from: 0, to: 100000, rate: 5 }] }).success).toBe(true)
  })

  test("malformed stored rule JSON fails closed", () => {
    expect(() => pickEffectiveRules([{ key: "TDS", version: 1, effectiveFrom: "2026-04-01", isActive: true, config: "{" }], "2026-11")).toThrow("Invalid JSON")
  })

  test("accepts every shipped statutory default", () => {
    for (const rule of [...STATUTORY_FY2025_26, ...STATUTORY_FY2026_27]) {
      const result = statutoryConfigSchema.safeParse(rule.config)
      expect(result.success, `${rule.key} v${rule.version}: ${result.error?.message}`).toBe(true)
    }
  })
})

describe("financial-year tax projection", () => {
  test("uses YTD earnings plus remaining months", () => {
    const result = computePayslip(
      { grossMonthly: 100000, basicPercent: 50, hraPercent: 20, components: [], period: "2026-10", ytdGross: 600000, monthsRemaining: 6 },
      { TDS: tds },
    )
    expect((result.taxBreakup.TDS as { annualGross: number }).annualGross).toBe(1_200_000)
  })

  test("does not project current-month LOP across future months", () => {
    const result = computePayslip(
      { grossMonthly: 100000, basicPercent: 50, hraPercent: 20, components: [], period: "2026-10", ytdGross: 500000, monthsRemaining: 6, lopDays: 15 },
      { TDS: tds },
    )
    expect((result.taxBreakup.TDS as { annualGross: number }).annualGross).toBe(1_051_613)
  })

  test("accounts for mid-year joining and exit dates", () => {
    expect(fiscalYearStart("2026-03")).toBe("2025-04-01")
    expect(fiscalYearStart("2026-04")).toBe("2026-04-01")
    expect(monthsRemainingInFiscalYear("2026-10", "2026-10-15", null)).toBe(6)
    expect(monthsRemainingInFiscalYear("2026-10", null, "2026-12-31")).toBe(3)
  })

  test("refuses negative net pay", () => {
    expect(() => computePayslip(
      { grossMonthly: 10000, basicPercent: 50, hraPercent: 20, components: [{ name: "Recovery", type: "DEDUCTION", amount: 50000 }], period: "2026-11" },
      { TDS: tds },
    )).toThrow("deductions exceed earnings")
  })
})

describe("TDS declaration capture (OLD regime chapter VI-A)", () => {
  const base = { grossMonthly: 100000, basicPercent: 50, hraPercent: 20, components: [], period: "2026-10", monthsRemaining: 12 }
  const annualTaxable = (r: ReturnType<typeof computePayslip>) => (r.taxBreakup.TDS as { annualTaxable: number }).annualTaxable
  const declaredIn = (r: ReturnType<typeof computePayslip>) => (r.taxBreakup.TDS as { declaredDeductions: Record<string, number> | null }).declaredDeductions

  test("declared deductions reduce OLD-regime taxable income", () => {
    const without = computePayslip({ ...base, taxRegime: "OLD" }, { TDS: tds })
    const with80c = computePayslip({ ...base, taxRegime: "OLD", declarations: { section80C: 100000 } }, { TDS: tds })
    expect(annualTaxable(with80c)).toBe(annualTaxable(without) - 100000)
    // the payslip records exactly what was declared (transparency)
    expect(declaredIn(with80c)).toMatchObject({ section80C: 100000 })
    expect(declaredIn(without)).toBeNull()
  })

  test("80C declaration is capped together with employee EPF", () => {
    // EPF wage = min(basic 50k, ceiling 15k) = 15k → 1800/mo = 21,600/yr.
    // Without declarations 21,600 already reduces 80C; declaring 200k lifts the
    // combined 80C to its 150k cap → net extra reduction = 150,000 − 21,600.
    const result = computePayslip({ ...base, taxRegime: "OLD", declarations: { section80C: 200000 } }, { TDS: tds })
    expect(annualTaxable(result)).toBe(annualTaxable(computePayslip({ ...base, taxRegime: "OLD" }, { TDS: tds })) - 128400)
  })

  test("80CCD(1B), 80D, home-loan interest and HRA exemption stack with caps", () => {
    const result = computePayslip({
      ...base, taxRegime: "OLD",
      declarations: { section80CCD1B: 80000, section80D: 25000, homeLoanInterest: 300000, hraExemption: 96000 },
    }, { TDS: tds })
    // 80CCD(1B) capped at 50k, home-loan interest capped at 200k
    expect(annualTaxable(result)).toBe(annualTaxable(computePayslip({ ...base, taxRegime: "OLD" }, { TDS: tds })) - 371000)
  })

  test("NEW regime ignores declarations entirely", () => {
    const without = computePayslip({ ...base, taxRegime: "NEW" }, { TDS: tds })
    const withDeclarations = computePayslip({ ...base, taxRegime: "NEW", declarations: { section80C: 150000, section80D: 25000 } }, { TDS: tds })
    expect(annualTaxable(withDeclarations)).toBe(annualTaxable(without))
    expect(declaredIn(withDeclarations)).toBeNull()
  })

  test("negative or malformed declarations are treated as zero", () => {
    const result = computePayslip({ ...base, taxRegime: "OLD", declarations: { section80C: -5000 } }, { TDS: tds })
    expect(declaredIn(result)?.section80C).toBe(0)
  })
})
