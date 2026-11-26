// ---------------------------------------------------------------------------
// Default statutory rule sets — FY 2025-26 (v1) and FY 2026-27 (v2).
//
// SINGLE SOURCE OF TRUTH shared by the database seed and tenant provisioning,
// so the two can never drift. These are DEFAULTS: every value here is stored
// as tenant-level, versioned, effective-dated configuration and can be
// changed per tenant without code changes.
//
// COMPLIANCE BASELINE — Nov 2026 (FY 2026-27):
//   • EPF  12% employee / 12% employer (EPS 8.33% + EPF 3.67% + EDLI 0.5% +
//          admin 0.5%), statutory wage ceiling ₹15,000
//   • ESI  0.75% employee / 3.25% employer, wage ceiling ₹21,000
//          (₹25,000 for persons with disability)
//   • PT   Karnataka default (≤ ₹25,000 nil; > ₹25,000 ₹200 — 1 Apr 2023
//          notification). Maharashtra reference kept alongside. Annual cap
//          ₹2,500 (Art. 276, Constitution of India).
//   • TDS  New regime (Finance Act 2025 positions continued): ₹0–4L nil,
//          4–8L 5%, 8–12L 10%, 12–16L 15%, 16–20L 20%, 20–24L 25%, >24L 30%,
//          standard deduction ₹75,000, §87A rebate ₹60,000 up to ₹12L
//          taxable income, surcharge 10/15/25% with marginal relief, cess 4%.
//   • LWF  Not enabled by default — configure per state schedule.
//   • Gratuity provision 4.81% of basic (15/26 ÷ 12).
//
// VERIFICATION NOTE: statutory positions change with notifications — see
// COMPLIANCE.md for the annual review checklist before production go-live.
// ---------------------------------------------------------------------------

export type StatutoryRuleKey = "EPF" | "ESI" | "PT" | "TDS" | "GRATUITY" | "LWF" | "OTHER"

export interface StatutoryRuleDef {
  key: StatutoryRuleKey
  name: string
  config: Record<string, unknown>
  version: number
  effectiveFrom: string // YYYY-MM-DD
}

const FY26_TDS = {
  enabled: true,
  regime: "NEW",
  standardDeduction: 75000,
  slabs: [
    { from: 0, to: 400000, rate: 0 },
    { from: 400000, to: 800000, rate: 5 },
    { from: 800000, to: 1200000, rate: 10 },
    { from: 1200000, to: 1600000, rate: 15 },
    { from: 1600000, to: 2000000, rate: 20 },
    { from: 2000000, to: 2400000, rate: 25 },
    { from: 2400000, to: null, rate: 30 },
  ],
  rebate87A: { maxIncome: 1200000, maxAmount: 60000 },
  surchargeSlabs: [
    { from: 5000000, rate: 10 },
    { from: 10000000, rate: 15 },
    { from: 20000000, rate: 25 },
  ],
  cessRate: 4,
  // ------- OLD regime (optional; employees may opt out of the new regime) -------
  standardDeductionOld: 50000,
  slabsOld: [
    { from: 0, to: 250000, rate: 0 },
    { from: 250000, to: 500000, rate: 5 },
    { from: 500000, to: 1000000, rate: 20 },
    { from: 1000000, to: null, rate: 30 },
  ],
  rebate87AOld: { maxIncome: 500000, maxAmount: 12500 },
  deduction80C: { cap: 150000, includeEPF: true },
  surchargeSlabsOld: [
    { from: 5000000, rate: 10 },
    { from: 10000000, rate: 15 },
    { from: 20000000, rate: 25 },
    { from: 50000000, rate: 37 },
  ],
}

const FY25_TDS = {
  ...FY26_TDS,
  // FY 2025-26 (Finance Act 2025) introduced this slab set; kept identical for
  // the FY 2026-27 set pending the Finance Act 2026 position.
}

const EPF_CFG = {
  enabled: true,
  employeeRate: 12,
  employerRate: 12,
  epsRate: 8.33,
  epsCeiling: 15000,
  edliRate: 0.5,
  adminRate: 0.5,
  wageCeiling: 15000,
}

const ESI_CFG = {
  enabled: true,
  employeeRate: 0.75,
  employerRate: 3.25,
  grossCeiling: 21000,
  disabilityCeiling: 25000,
}

const PT_CFG = {
  enabled: true,
  state: "KA",
  // Monthly professional-tax slabs by state. Amounts are the monthly deduction
  // where the state collects monthly; half-yearly states are noted separately.
  slabsByState: {
    KA: [{ min: 0, max: 25000, amount: 0 }, { min: 25000, max: null, amount: 200 }],
    MH: [
      { min: 0, max: 7500, amount: 0 },
      { min: 7500, max: 10000, amount: 175 },
      { min: 10000, max: null, amount: 200 },
    ],
    WB: [
      { min: 0, max: 10000, amount: 0 },
      { min: 10000, max: 15000, amount: 110 },
      { min: 15000, max: 25000, amount: 130 },
      { min: 25000, max: 40000, amount: 150 },
      { min: 40000, max: null, amount: 200 },
    ],
    AP: [{ min: 0, max: 15000, amount: 0 }, { min: 15000, max: 20000, amount: 150 }, { min: 20000, max: null, amount: 200 }],
    TS: [{ min: 0, max: 15000, amount: 0 }, { min: 15000, max: 20000, amount: 150 }, { min: 20000, max: null, amount: 200 }],
    GJ: [{ min: 0, max: 12000, amount: 0 }, { min: 12000, max: null, amount: 200 }],
    MP: [
      { min: 0, max: 18750, amount: 0 },
      { min: 18750, max: 25000, amount: 125 },
      { min: 25000, max: 33333, amount: 167 },
      { min: 33333, max: null, amount: 208 },
    ],
    OD: [{ min: 0, max: 13304, amount: 0 }, { min: 13304, max: 25000, amount: 125 }, { min: 25000, max: null, amount: 200 }],
    AS: [
      { min: 0, max: 10000, amount: 0 },
      { min: 10000, max: 15000, amount: 150 },
      { min: 15000, max: 25000, amount: 180 },
      { min: 25000, max: null, amount: 208 },
    ],
    BR: [
      { min: 0, max: 30000, amount: 0 },
      { min: 30000, max: 45000, amount: 150 },
      { min: 45000, max: 75000, amount: 300 },
      { min: 75000, max: null, amount: 500 },
    ],
    JH: [
      { min: 0, max: 25000, amount: 0 },
      { min: 25000, max: 40000, amount: 100 },
      { min: 40000, max: 60000, amount: 150 },
      { min: 60000, max: null, amount: 200 },
    ],
    PB: [{ min: 0, max: 20833, amount: 0 }, { min: 20833, max: null, amount: 200 }],
    RJ: [{ min: 0, max: 12500, amount: 0 }, { min: 12500, max: 25000, amount: 150 }, { min: 25000, max: null, amount: 200 }],
    UK: [
      { min: 0, max: 10000, amount: 0 },
      { min: 10000, max: 15000, amount: 150 },
      { min: 15000, max: 20000, amount: 180 },
      { min: 20000, max: null, amount: 208 },
    ],
  },
  // Legacy single-state keys kept for tenants whose config predates slabsByState
  slabs: [{ min: 0, max: 25000, amount: 0 }, { min: 25000, max: null, amount: 200 }],
  annualCap: 2500,
  februaryAmount: null,
  februaryAmountByState: { MH: 300 },
  stateSlabs: {
    KA: "Karnataka (1 Apr 2023): ≤ ₹25,000 nil; > ₹25,000 ₹200/month.",
    MH: "Maharashtra: ≤ ₹7,500 nil; ₹7,501–10,000 ₹175; > ₹10,000 ₹200 (February ₹300). Annual total stays within the ₹2,500 cap.",
    WB: "West Bengal: monthly slabs ₹0–200; February adjustment keeps the annual total at ₹2,500.",
    TN: "Tamil Nadu and Kerala collect PT half-yearly — configure the half-yearly schedule with your payroll policy before enabling.",
    KL: "Kerala collects PT half-yearly — configure the half-yearly schedule before enabling.",
  },
  note: "Slabs are plain JSON — set `state` and, if needed, override `slabsByState` for your state before processing payroll.",
}

const GRATUITY_CFG = { enabled: true, rate: 4.81, note: "Monthly provisioning: 15/26 of basic per completed year of service ÷ 12." }

const LWF_CFG = {
  enabled: false,
  employeeAmount: 0,
  employerAmount: 0,
  frequency: "HALF_YEARLY",
  note: "Labour Welfare Fund is state-specific. Enable after confirming your state's schedule and amounts.",
}

const NAMES: Record<string, string> = {
  EPF: "Provident Fund",
  ESI: "ESIC",
  PT: "Professional Tax",
  TDS: "Income Tax (TDS)",
  GRATUITY: "Gratuity Provision",
  LWF: "Labour Welfare Fund",
}

/** FY 2025-26 rule set (effective 1 Apr 2025) — historical baseline. */
export const STATUTORY_FY2025_26: StatutoryRuleDef[] = [
  { key: "EPF", name: NAMES.EPF, config: EPF_CFG, version: 1, effectiveFrom: "2025-04-01" },
  { key: "ESI", name: NAMES.ESI, config: ESI_CFG, version: 1, effectiveFrom: "2025-04-01" },
  { key: "PT", name: NAMES.PT, config: PT_CFG, version: 1, effectiveFrom: "2025-04-01" },
  { key: "TDS", name: NAMES.TDS, config: FY25_TDS, version: 1, effectiveFrom: "2025-04-01" },
  { key: "GRATUITY", name: NAMES.GRATUITY, config: GRATUITY_CFG, version: 1, effectiveFrom: "2025-04-01" },
  { key: "LWF", name: NAMES.LWF, config: LWF_CFG, version: 1, effectiveFrom: "2025-04-01" },
]

/** EPF wage ceiling revision: ₹25,000 from 17 Sep 2026 (EPFO notification).
 * Wage month September 2026 is split (days before/after the 17th per the EPFO
 * FAQ); the first full month on the new ceiling is October 2026, so the new
 * version takes effect 2026-10-01. */
const EPF_CFG_CEILING_25K = {
  ...EPF_CFG,
  epsCeiling: 25000,
  wageCeiling: 25000,
}

/** FY 2026-27 rule set (effective 1 Apr 2026) — in force for Nov 2026 payroll. */
export const STATUTORY_FY2026_27: StatutoryRuleDef[] = [
  { key: "EPF", name: NAMES.EPF, config: EPF_CFG, version: 2, effectiveFrom: "2026-04-01" },
  { key: "EPF", name: NAMES.EPF, config: EPF_CFG_CEILING_25K, version: 3, effectiveFrom: "2026-10-01" },
  { key: "ESI", name: NAMES.ESI, config: ESI_CFG, version: 2, effectiveFrom: "2026-04-01" },
  { key: "PT", name: NAMES.PT, config: PT_CFG, version: 2, effectiveFrom: "2026-04-01" },
  { key: "TDS", name: NAMES.TDS, config: FY26_TDS, version: 2, effectiveFrom: "2026-04-01" },
  { key: "GRATUITY", name: NAMES.GRATUITY, config: GRATUITY_CFG, version: 2, effectiveFrom: "2026-04-01" },
  { key: "LWF", name: NAMES.LWF, config: LWF_CFG, version: 2, effectiveFrom: "2026-04-01" },
]

/**
 * Rule set effective for a date (used by provisioning: new tenants get the
 * currently-in-force defaults as their version 1).
 */
export function statutoryRulesEffectiveOn(dateISO: string): StatutoryRuleDef[] {
  const base = dateISO >= "2026-04-01" ? STATUTORY_FY2026_27 : STATUTORY_FY2025_26
  // Only the latest effective version per key is "in force" on the date — a FY
  // set can carry mid-year revisions (e.g. the EPF ₹25k ceiling from Oct 2026).
  const latestByKey = new Map<string, StatutoryRuleDef>()
  for (const def of base) {
    if (def.effectiveFrom > dateISO) continue
    const current = latestByKey.get(def.key)
    if (!current || def.effectiveFrom >= current.effectiveFrom) latestByKey.set(def.key, def)
  }
  // re-version as v1 — it is this tenant's first rule set
  return [...latestByKey.values()].map((r) => ({ ...r, version: 1 }))
}
