// WorkZen HR — maintained statutory presets (SaaS-owned, CA-reviewable data).
//
// Zoho-style model: the product ships the statutory tables and keeps them
// versioned, instead of asking every tenant to invent them. Values here are
// configuration data sourced from the official Finance Act notifications for
// the relevant year, not legal advice: each preset carries its source and a
// confidence level. Tenants may override anything per rule version, and
// employers verify figures against the official notifications (the software
// vendor stance — see docs/COMPLIANCE_PAYROLL_INDIA.md).
//
// This file is client-safe (no DB imports): the payroll rule editor consumes
// it to fill Professional Tax slabs for the selected state and per-FY
// statutory defaults.

export const PT_PRESETS_LAST_REVIEWED = "2026-12-08";

export interface PtSlabPreset {
  /** Inclusive upper bound of monthly gross; null = open-ended top band. */
  upToMonthlyGross: number | null;
  amount: number;
}

export interface PtStatePreset {
  code: string;
  name: string;
  /** How the state assesses PT; the engine always deducts monthly. */
  frequency: "MONTHLY" | "HALF_YEARLY" | "ANNUAL";
  slabs: PtSlabPreset[];
  /** Extra deduction in February (common in MH/KA). */
  februaryAmount?: number;
  /** Statutory annual cap when the state has one. */
  annualCap?: number;
  effectiveFrom: string;
  confidence: "HIGH" | "MEDIUM";
  note: string;
}

// Slabs compiled for FY 2026-27. Only states whose published slabs agree
// across the references we checked are shipped; states with disputed or
// half-yearly/local-body structures stay manual until a CA verifies them.
export const PT_STATE_PRESETS: PtStatePreset[] = [
  {
    code: "MH",
    name: "Maharashtra",
    frequency: "MONTHLY",
    slabs: [
      { upToMonthlyGross: 7500, amount: 0 },
      { upToMonthlyGross: 10000, amount: 175 },
      { upToMonthlyGross: null, amount: 200 },
    ],
    februaryAmount: 300,
    annualCap: 2500,
    effectiveFrom: "2026-04-01",
    confidence: "HIGH",
    note: "Men. Women earning up to ₹25,000/month are exempt (since Apr 2023). ₹300 in February.",
  },
  {
    code: "KA",
    name: "Karnataka",
    frequency: "MONTHLY",
    slabs: [
      { upToMonthlyGross: 24999, amount: 0 },
      { upToMonthlyGross: null, amount: 200 },
    ],
    februaryAmount: 300,
    annualCap: 2400,
    effectiveFrom: "2026-04-01",
    confidence: "HIGH",
    note: "Nil up to ₹24,999/month. ₹300 in February.",
  },
  {
    code: "GJ",
    name: "Gujarat",
    frequency: "MONTHLY",
    slabs: [
      { upToMonthlyGross: 5999, amount: 0 },
      { upToMonthlyGross: 8999, amount: 80 },
      { upToMonthlyGross: 11999, amount: 150 },
      { upToMonthlyGross: null, amount: 200 },
    ],
    annualCap: 2400,
    effectiveFrom: "2026-04-01",
    confidence: "HIGH",
    note: "Monthly slabs on gross salary.",
  },
  {
    code: "AP",
    name: "Andhra Pradesh",
    frequency: "MONTHLY",
    slabs: [
      { upToMonthlyGross: 15000, amount: 0 },
      { upToMonthlyGross: 20000, amount: 150 },
      { upToMonthlyGross: null, amount: 200 },
    ],
    annualCap: 2400,
    effectiveFrom: "2026-04-01",
    confidence: "HIGH",
    note: "Same slab structure as Telangana (undivided AP Act).",
  },
  {
    code: "TS",
    name: "Telangana",
    frequency: "MONTHLY",
    slabs: [
      { upToMonthlyGross: 15000, amount: 0 },
      { upToMonthlyGross: 20000, amount: 150 },
      { upToMonthlyGross: null, amount: 200 },
    ],
    annualCap: 2400,
    effectiveFrom: "2026-04-01",
    confidence: "HIGH",
    note: "Nil up to ₹15,000/month.",
  },
  {
    code: "DL",
    name: "Delhi",
    frequency: "MONTHLY",
    slabs: [{ upToMonthlyGross: null, amount: 0 }],
    effectiveFrom: "2026-04-01",
    confidence: "HIGH",
    note: "Professional tax is not levied on salaried employees.",
  },
  {
    code: "UP",
    name: "Uttar Pradesh",
    frequency: "MONTHLY",
    slabs: [{ upToMonthlyGross: null, amount: 0 }],
    effectiveFrom: "2026-04-01",
    confidence: "HIGH",
    note: "Professional tax is not levied on salaried employees.",
  },
  {
    code: "HR",
    name: "Haryana",
    frequency: "MONTHLY",
    slabs: [{ upToMonthlyGross: null, amount: 0 }],
    effectiveFrom: "2026-04-01",
    confidence: "HIGH",
    note: "Professional tax is not levied on salaried employees.",
  },
];

/** Engine-safe cap for an open-ended band (must stay finite & increasing). */
export const PT_OPEN_ENDED_CAP = 9_999_999;

export function presetByCode(code: string | null | undefined): PtStatePreset | undefined {
  if (!code) return undefined;
  return PT_STATE_PRESETS.find((p) => p.code === code);
}

/** Convert a preset into the string rows the payroll rule editor edits. */
export function presetToSlabRows(preset: PtStatePreset): { upTo: string; value: string }[] {
  return preset.slabs.map((s) => ({
    upTo: String(s.upToMonthlyGross ?? PT_OPEN_ENDED_CAP),
    value: String(s.amount),
  }));
}

/**
 * February PT amount for a slab-based deduction. Some states (MH, KA) deduct a
 * larger amount in February so the year totals their annual cap; that top-up
 * applies only to the highest band. A nil-slab employee (gross below the
 * exemption limit) stays at nil, and a middle band keeps its own rate:
 * applying the February amount blindly over-deducted both.
 */
export function februaryPtAmount(
  slabAmount: number,
  slabs: readonly { amount: number }[],
  februaryAmount: number | null | undefined
): number {
  if (februaryAmount == null) return slabAmount;
  const topAmount = slabs.reduce((max, s) => Math.max(max, s.amount), 0);
  return slabAmount > 0 && slabAmount === topAmount ? Math.max(0, februaryAmount) : slabAmount;
}

/**
 * Professional tax for a monthly gross under a preset. `month` is 1-12
 * (February can carry an extra amount in some states). The annual cap is
 * deliberately not applied here: it needs year-to-date figures, which the
 * payroll run owns.
 */
export function ptForPreset(preset: PtStatePreset, monthlyGross: number, month?: number): number {
  if (monthlyGross <= 0) return 0;
  const slab = preset.slabs.find(
    (s) => s.upToMonthlyGross === null || monthlyGross <= s.upToMonthlyGross
  );
  const base = slab?.amount ?? 0;
  if (month === 2) return februaryPtAmount(base, preset.slabs, preset.februaryAmount);
  return base;
}
