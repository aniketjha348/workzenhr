import { describe, expect, test } from "bun:test"
import { exceedsOnlinePaymentLimit, MAX_ONLINE_PAYMENT_INR, orderAmountForPlan } from "../src/lib/plans"

describe("order amount (server-side billing math)", () => {
  const professional = { priceMonthly: 45, priceAnnual: 450 }

  test("monthly order = per-employee price × active seats", () => {
    expect(orderAmountForPlan(professional, "MONTHLY", 12)).toBe(540)
  })

  test("annual order = annual per-employee price × seats (not 12× monthly)", () => {
    expect(orderAmountForPlan(professional, "ANNUAL", 12)).toBe(5400)
  })

  test("a workspace always pays for at least 1 seat", () => {
    expect(orderAmountForPlan(professional, "MONTHLY", 0)).toBe(45)
  })

  test("free plan orders are ₹0 (applied without payment)", () => {
    expect(orderAmountForPlan({ priceMonthly: 0, priceAnnual: 0 }, "MONTHLY", 25)).toBe(0)
    expect(orderAmountForPlan({ priceMonthly: 0, priceAnnual: 0 }, "ANNUAL", 25)).toBe(0)
  })

  test("amounts are whole rupees", () => {
    expect(Number.isInteger(orderAmountForPlan({ priceMonthly: 37.5, priceAnnual: 375 }, "MONTHLY", 3))).toBe(true)
  })

  test("online Razorpay checkout is capped at ₹1,00,000", () => {
    expect(MAX_ONLINE_PAYMENT_INR).toBe(100_000)
    expect(exceedsOnlinePaymentLimit(100_000)).toBe(false)
    expect(exceedsOnlinePaymentLimit(100_001)).toBe(true)
  })
})
