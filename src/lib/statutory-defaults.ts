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

export interface StatutoryRuleDef {
  key: string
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
  slabs: [
    { min: 0, max: 25000, amount: 0 },
    { min: 25000, max: null, amount: 200 },
  ],
  annualCap: 2500,
  februaryAmount: null,
  stateSlabs: {
    KA: "Karnataka (1 Apr 2023): ≤ ₹25,000 nil; > ₹25,000 ₹200/month.",
    MH: "Maharashtra: ≤ ₹7,999 nil; ₹8,000–12,000 ₹160; > ₹12,000 ₹200 (February ₹300). Annual total stays within the ₹2,500 cap.",
  },
  note: "Slabs are plain JSON — configure your state's schedule before processing payroll.",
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

/** FY 2026-27 rule set (effective 1 Apr 2026) — in force for Nov 2026 payroll. */
export const STATUTORY_FY2026_27: StatutoryRuleDef[] = [
  { key: "EPF", name: NAMES.EPF, config: EPF_CFG, version: 2, effectiveFrom: "2026-04-01" },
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
  // re-version as v1 — it is this tenant's first rule set
  return base.map((r) => ({ ...r, version: 1 }))
}
