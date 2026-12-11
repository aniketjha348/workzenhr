import type { PayrollRuleConfig } from "../types";
import { CHAPTER_VIA_CAPS, type ChapterVIACaps } from "./chapter-vi-a";

// ---------------------------------------------------------------------------
// Per-financial-year statutory presets (PF / ESI / TDS / Chapter VI-A caps).
//
// One entry per financial year legislated to date. `normalizeRuleConfig`
// fills MISSING config fields from the preset for the rule's effective
// financial year; tenant-published values always win. PF/ESI rates and the
// old-regime schedule did not change across these years; the new-regime
// slabs/rebate changed with the Finance Act 2025 (FY2025-26), and the
// Income-tax Act 2025 renumbering from FY2026-27 left the figures unchanged.
// ---------------------------------------------------------------------------

export interface FyStatutoryPreset {
  financialYear: string;
  label: string;
  /** Legislating instrument the figures come from. */
  source: string;
  pf: PayrollRuleConfig["pf"];
  esi: PayrollRuleConfig["esi"];
  tds: Partial<PayrollRuleConfig["tds"]>;
  chapterVIACaps: ChapterVIACaps;
}

const PF_PRESET: PayrollRuleConfig["pf"] = {
  enabled: true,
  employeeRate: 0.12,
  employerRate: 0.12,
  wageCeilingMonthly: 15000,
};
const ESI_PRESET: PayrollRuleConfig["esi"] = {
  enabled: true,
  employeeRate: 0.0075,
  employerRate: 0.0325,
  grossThresholdMonthly: 21000,
};
const OLD_REGIME_PRESET: Partial<PayrollRuleConfig["tds"]> = {
  oldStandardDeductionAnnual: 50000,
  oldSlabs: [
    { upToAnnualIncome: 250000, rate: 0 },
    { upToAnnualIncome: 500000, rate: 0.05 },
    { upToAnnualIncome: 1000000, rate: 0.2 },
    { upToAnnualIncome: Number.MAX_SAFE_INTEGER, rate: 0.3 },
  ],
  oldRebateLimitAnnual: 500000,
  oldRebateMaxAmount: 12500,
  oldSurchargeSlabs: [
    { upToAnnualIncome: 5000000, rate: 0 },
    { upToAnnualIncome: 10000000, rate: 0.1 },
    { upToAnnualIncome: 20000000, rate: 0.15 },
    { upToAnnualIncome: 50000000, rate: 0.25 },
    { upToAnnualIncome: Number.MAX_SAFE_INTEGER, rate: 0.37 },
  ],
  seniorBasicExemptionAnnual: 300000,
  verySeniorBasicExemptionAnnual: 500000,
};
const SURCHARGE_PRESET: Partial<PayrollRuleConfig["tds"]> = {
  surchargeSlabs: [
    { upToAnnualIncome: 5000000, rate: 0 },
    { upToAnnualIncome: 10000000, rate: 0.1 },
    { upToAnnualIncome: 20000000, rate: 0.15 },
    { upToAnnualIncome: Number.MAX_SAFE_INTEGER, rate: 0.25 },
  ],
  marginalRelief: true,
};

export const FY_STATUTORY_PRESETS: FyStatutoryPreset[] = [
  {
    financialYear: "2024-25",
    label: "FY 2024-25 (Finance Act 2024)",
    source: "Finance Act 2024 (Income-tax Act, 1961): new-regime slabs 3/7/10/12/15L, ₹75,000 standard deduction, 87A rebate to ₹7,00,000 (max ₹25,000), no marginal relief (began FY2025-26)",
    pf: PF_PRESET,
    esi: ESI_PRESET,
    chapterVIACaps: CHAPTER_VIA_CAPS,
    tds: {
      standardDeductionAnnual: 75000,
      slabs: [
        { upToAnnualIncome: 300000, rate: 0 },
        { upToAnnualIncome: 700000, rate: 0.05 },
        { upToAnnualIncome: 1000000, rate: 0.1 },
        { upToAnnualIncome: 1200000, rate: 0.15 },
        { upToAnnualIncome: 1500000, rate: 0.2 },
        { upToAnnualIncome: Number.MAX_SAFE_INTEGER, rate: 0.3 },
      ],
      cessRate: 0.04,
      rebateLimitAnnual: 700000,
      rebateMaxAmount: 25000,
      // Task 10 (H3): 87A marginal relief began FY2025-26, not FY2024-25.
      rebateMarginalRelief: false,
      ...OLD_REGIME_PRESET,
      ...SURCHARGE_PRESET,
    },
  },
  {
    financialYear: "2025-26",
    label: "FY 2025-26 (Finance Act 2025)",
    source: "Finance Act 2025 (Income-tax Act, 1961): new-regime slabs 4/8/12/16/20/24L, ₹75,000 standard deduction, 87A rebate to ₹12,00,000 (max ₹60,000) with marginal relief",
    pf: PF_PRESET,
    esi: ESI_PRESET,
    chapterVIACaps: CHAPTER_VIA_CAPS,
    tds: {
      standardDeductionAnnual: 75000,
      slabs: [
        { upToAnnualIncome: 400000, rate: 0 },
        { upToAnnualIncome: 800000, rate: 0.05 },
        { upToAnnualIncome: 1200000, rate: 0.1 },
        { upToAnnualIncome: 1600000, rate: 0.15 },
        { upToAnnualIncome: 2000000, rate: 0.2 },
        { upToAnnualIncome: 2400000, rate: 0.25 },
        { upToAnnualIncome: Number.MAX_SAFE_INTEGER, rate: 0.3 },
      ],
      cessRate: 0.04,
      rebateLimitAnnual: 1200000,
      rebateMaxAmount: 60000,
      rebateMarginalRelief: true,
      ...OLD_REGIME_PRESET,
      ...SURCHARGE_PRESET,
    },
  },
  {
    financialYear: "2026-27",
    label: "FY 2026-27 (Income-tax Act 2025)",
    source: "Income-tax Act 2025 (in force 2026-04-01) renumbering; Finance Act 2026 left FY2025-26 slabs, standard deduction and rebate unchanged — identical figures to FY2025-26",
    pf: PF_PRESET,
    esi: ESI_PRESET,
    chapterVIACaps: CHAPTER_VIA_CAPS,
    tds: {
      standardDeductionAnnual: 75000,
      slabs: [
        { upToAnnualIncome: 400000, rate: 0 },
        { upToAnnualIncome: 800000, rate: 0.05 },
        { upToAnnualIncome: 1200000, rate: 0.1 },
        { upToAnnualIncome: 1600000, rate: 0.15 },
        { upToAnnualIncome: 2000000, rate: 0.2 },
        { upToAnnualIncome: 2400000, rate: 0.25 },
        { upToAnnualIncome: Number.MAX_SAFE_INTEGER, rate: 0.3 },
      ],
      cessRate: 0.04,
      rebateLimitAnnual: 1200000,
      rebateMaxAmount: 60000,
      rebateMarginalRelief: true,
      ...OLD_REGIME_PRESET,
      ...SURCHARGE_PRESET,
    },
  },
];

/** Shipped preset for a "YYYY-YY" financial year, when one exists. */
export function presetForFinancialYear(
  financialYear: string | null | undefined
): FyStatutoryPreset | undefined {
  if (!financialYear) return undefined;
  return FY_STATUTORY_PRESETS.find((p) => p.financialYear === financialYear);
}

/** Indian financial year ("YYYY-YY", Apr–Mar) containing a "YYYY-MM-DD" date. */
export function financialYearForDate(date: string | null | undefined): string | undefined {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date ?? "");
  if (!m) return undefined;
  const year = Number(m[1]);
  const month = Number(m[2]);
  const startYear = month >= 4 ? year : year - 1;
  return `${startYear}-${String((startYear + 1) % 100).padStart(2, "0")}`;
}
