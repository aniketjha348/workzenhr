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
