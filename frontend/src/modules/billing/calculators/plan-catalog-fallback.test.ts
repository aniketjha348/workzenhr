import { describe, expect, test } from "bun:test";
import { PLAN_CATALOG_FALLBACK } from "./plan-catalog-fallback";
import { monthlyPrice, validatePlanPricing } from "./pricing-core";

describe("plan catalog fallback", () => {
  test("matches the seeded V39/V44 catalog (keys, prices, seats, popularity)", () => {
    expect(PLAN_CATALOG_FALLBACK.map((p) => p.key)).toEqual([
      "starter",
      "professional",
      "business",
      "enterprise",
    ]);
    expect(PLAN_CATALOG_FALLBACK.map((p) => [p.priceMonthly, p.priceYearly, p.maxEmployees])).toEqual([
      [0, 0, 10],
      [149, 1490, 100],
      [249, 2490, 500],
      [499, 4990, 100000],
    ]);
    expect(PLAN_CATALOG_FALLBACK.map((p) => p.isPopular)).toEqual([false, true, false, false]);
    expect(PLAN_CATALOG_FALLBACK.map((p) => p.pricing.includedSeats)).toEqual([10, 0, 0, 0]);
    expect(PLAN_CATALOG_FALLBACK.map((p) => p.pricing.annualPolicy)).toEqual([
      "TWELVE_MONTHS",
      "TWO_MONTHS_FREE",
      "TWO_MONTHS_FREE",
      "CUSTOM",
    ]);
  });

  test("every fallback pricing config is valid for the pricing engine", () => {
    for (const plan of PLAN_CATALOG_FALLBACK) {
      expect(validatePlanPricing(plan.pricing)).toEqual([]);
      expect(plan.pricing.perSeatMonthlyPaise).toBe(plan.priceMonthly * 100);
      expect(plan.pricing.perSeatYearlyPaise).toBe(plan.priceYearly * 100);
      expect(plan.pricing.maxSeats).toBe(plan.maxEmployees);
    }
  });

  test("quotes every paid seat (V47 set included seats to zero on paid plans)", () => {
    const professional = PLAN_CATALOG_FALLBACK[1]!;
    const outcome = monthlyPrice(professional.pricing, 30);
    expect(outcome.ok).toBe(true);
    if (outcome.ok) {
      expect(outcome.billableSeats).toBe(30);
      expect(outcome.amountPaise).toBe(30 * 14900);
    }
    const starter = PLAN_CATALOG_FALLBACK[0]!;
    const free = monthlyPrice(starter.pricing, 10);
    expect(free.ok).toBe(true);
    if (free.ok) expect(free.amountPaise).toBe(0);
  });
});
