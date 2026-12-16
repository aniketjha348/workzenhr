import { describe, expect, test } from "bun:test";
import { applyRebate, applySurcharge, progressiveTax, ptFor } from "./payroll-engine-tax";
import { presetForFinancialYear } from "./statutory-presets-fy";

const fy2526 = presetForFinancialYear("2025-26")!;
const NEW_SLABS = fy2526.tds.slabs!;
const NEW_SURCHARGE = fy2526.tds.surchargeSlabs!;
const OLD_SLABS = fy2526.tds.oldSlabs!;
const OLD_SURCHARGE = fy2526.tds.oldSurchargeSlabs!;

describe("progressiveTax", () => {
  test("applies marginal bands, not a flat rate", () => {
    // 4L nil, 4L @5%, 4L @10%
    expect(progressiveTax(1_200_000, NEW_SLABS)).toBe(60_000);
  });

  test("taxes income above the last finite band at the top rate", () => {
    // 20k + 40k + 60k + 80k + 100k + 600k @30%
    expect(progressiveTax(3_000_000, NEW_SLABS)).toBe(480_000);
  });

  test("sorts unordered slabs before applying bands", () => {
    const shuffled = [...NEW_SLABS].reverse();
    expect(progressiveTax(1_200_000, shuffled)).toBe(60_000);
  });

  test("never returns negative tax", () => {
    expect(progressiveTax(-1, NEW_SLABS)).toBe(0);
  });
});

describe("applyRebate", () => {
  test("new regime: nil tax up to 12L", () => {
    const result = applyRebate({
      taxable: 1_200_000,
      tax: 60_000,
      limitAnnual: 1_200_000,
      maxRebate: 60_000,
      marginalRelief: true,
    });
    expect(result.rebate).toBe(60_000);
    expect(result.tax).toBe(0);
  });

  test("new regime: marginal relief caps tax at income above 12L", () => {
    // Taxable 12.5L: slab tax 67,500; excess over the limit is 50,000.
    const result = applyRebate({
      taxable: 1_250_000,
      tax: 67_500,
      limitAnnual: 1_200_000,
      maxRebate: 60_000,
      marginalRelief: true,
    });
    expect(result.tax).toBe(50_000);
    expect(result.rebate).toBe(17_500);
  });

  test("old regime: no marginal relief above the rebate limit", () => {
    const result = applyRebate({
      taxable: 510_000,
      tax: 14_000,
      limitAnnual: 500_000,
      maxRebate: 12_500,
      marginalRelief: false,
    });
    expect(result.rebate).toBe(0);
    expect(result.tax).toBe(14_000);
  });

  test("special-rate income does not count toward the 87A threshold", () => {
    const result = applyRebate({
      taxable: 1_300_000,
      tax: 75_000,
      limitAnnual: 1_200_000,
      maxRebate: 60_000,
      marginalRelief: false,
      excludedIncome: 100_000,
    });
    // Normal-rate income is 12L, so the full rebate applies.
    expect(result.rebate).toBe(60_000);
    expect(result.tax).toBe(15_000);
  });
});

describe("applySurcharge", () => {
  test("applies the 15% band with marginal relief", () => {
    const result = applySurcharge({
      taxable: 20_000_000,
      baseTax: 5_000_000,
      slabs: NEW_SLABS,
      surchargeSlabs: NEW_SURCHARGE,
      marginalRelief: true,
    });
    expect(result.surcharge).toBe(750_000);
    expect(result.tax).toBe(5_750_000);
  });

  test("top old-regime band (37%) applies above 5 crore", () => {
    const result = applySurcharge({
      taxable: 52_000_000,
      baseTax: 15_000_000,
      slabs: OLD_SLABS,
      surchargeSlabs: OLD_SURCHARGE,
      marginalRelief: true,
    });
    expect(result.surcharge).toBe(1_812_500);
    expect(result.tax).toBe(16_812_500);
  });

  test("no surcharge below the first threshold", () => {
    const result = applySurcharge({
      taxable: 4_000_000,
      baseTax: 1_005_000,
      slabs: NEW_SLABS,
      surchargeSlabs: NEW_SURCHARGE,
      marginalRelief: true,
    });
    expect(result.surcharge).toBe(0);
    expect(result.tax).toBe(1_005_000);
  });
});

describe("FY2024-25 preset rebate marginal relief (Task 10 H3)", () => {
  test("FY24-25 disables marginal relief; FY25-26 keeps it", () => {
    // Marginal relief above the 87A limit began FY2025-26. FY24-25 taxable
    // 710,000 → slab tax (710,000−300,000)×5% + (710,000−700,000)×10% =
    // 21,000, NOT capped at the 10,000 excess over the 700,000 limit.
    const fy2425 = presetForFinancialYear("2024-25")!;
    expect(fy2425.tds.rebateMarginalRelief).toBe(false);
    expect(fy2526.tds.rebateMarginalRelief).toBe(true);
    const result = applyRebate({
      taxable: 710_000,
      tax: 21_000,
      limitAnnual: 700_000,
      maxRebate: 25_000,
      marginalRelief: fy2425.tds.rebateMarginalRelief === true,
    });
    expect(result.rebate).toBe(0);
    expect(result.tax).toBe(21_000);
  });
});

describe("ptFor", () => {
  const slabs = [
    { upToGrossMonthly: 15_000, amount: 0 },
    { upToGrossMonthly: 20_000, amount: 150 },
    { upToGrossMonthly: 25_000, amount: 200 },
  ];

  test("uses the first covering slab", () => {
    expect(ptFor(18_000, slabs)).toBe(150);
  });

  test("top slab amount applies above the last configured slab", () => {
    expect(ptFor(250_001, slabs)).toBe(200);
  });

  test("zero/negative gross means no PT", () => {
    expect(ptFor(0, slabs)).toBe(0);
  });
});
