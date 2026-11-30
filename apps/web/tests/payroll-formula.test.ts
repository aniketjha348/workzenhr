import { describe, expect, test } from "bun:test"
import {
  computeFormulaEarnings,
  daysInPeriod,
  prorationFactor,
  statutoryFlags,
  type SalaryFormula,
} from "../src/lib/payroll-engine/formula"

const formula: SalaryFormula = {
  basicPercent: 50,
  hraPercent: 40,
  earnings: [
    { name: "Basic", type: "EARNING", percentOfGross: 50, isTaxable: true, isPfEligible: true, isEsiEligible: true },
    { name: "HRA", type: "EARNING", percentOfBasic: 40, isTaxable: false, isPfEligible: false, isEsiEligible: false },
    { name: "Special", type: "EARNING", amount: 1000, isTaxable: true, isPfEligible: false, isEsiEligible: false },
  ],
  deductions: [{ name: "Canteen", type: "DEDUCTION", amount: 200, preTax: false }],
}

describe("payroll formula engine", () => {
  test("daysInPeriod handles 28/30/31 day months", () => {
    expect(daysInPeriod("2026-02")).toBe(28)
    expect(daysInPeriod("2026-04")).toBe(30)
    expect(daysInPeriod("2026-11")).toBe(30)
    expect(daysInPeriod("2026-12")).toBe(31)
  })

  test("proration supports calendar days and fixed 30", () => {
    expect(prorationFactor({ basis: "CALENDAR_DAYS", period: "2026-02", paidDays: 28 })).toBe(1)
    expect(prorationFactor({ basis: "FIXED_30", period: "2026-02", paidDays: 28 })).toBeCloseTo(28 / 30)
    expect(prorationFactor({ basis: "CALENDAR_DAYS", period: "2026-11", paidDays: 15 })).toBe(0.5)
  })

  test("formula earnings compute basic, HRA and fixed components", () => {
    const out = computeFormulaEarnings(formula, 50000)
    expect(out.basic).toBe(25000)
    expect(out.hra).toBe(10000)
    expect(out.rows.map((r) => r.amount)).toEqual([25000, 10000, 1000])
  })

  test("statutory flags are preserved per component", () => {
    expect(statutoryFlags(formula.earnings[0])).toEqual({ isTaxable: true, isPfEligible: true, isEsiEligible: true })
    expect(statutoryFlags(formula.earnings[1])).toEqual({ isTaxable: false, isPfEligible: false, isEsiEligible: false })
  })
})
