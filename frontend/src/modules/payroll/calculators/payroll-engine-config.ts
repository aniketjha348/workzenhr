// WorkZen HR — Payroll engine (pure functions).
//
// IMPORTANT: statutory rates (PF / ESI / PT / TDS) are configuration DATA
// (PayrollRule.config, versioned per tenant) — never hardcoded in this engine.
// The defaults below are the shipped FY 2026-27 vendor preset (sourced from
// the Finance Act notifications, overridable per tenant rule version and
// selectable per financial year via statutory-presets.ts). Employers verify
// against the official notifications for their assessment year.
import type { PayrollRuleConfig } from "@/modules/payroll/types";
import { presetForFinancialYear } from "./statutory-presets";

export const DEFAULT_PAYROLL_RULE_CONFIG: PayrollRuleConfig = {
  pf: { enabled: true, employeeRate: 0.12, employerRate: 0.12, wageCeilingMonthly: 15000 },
  esi: { enabled: true, employeeRate: 0.0075, employerRate: 0.0325, grossThresholdMonthly: 21000 },
  professionalTax: {
    enabled: true,
    slabs: [
      { upToGrossMonthly: 12000, amount: 0 },
      { upToGrossMonthly: 15000, amount: 150 },
      { upToGrossMonthly: 999999999, amount: 200 },
    ],
  },
  tds: {
    enabled: true,
    standardDeductionAnnual: 75000,
    // 87A rebate — NEW regime: nil tax up to ₹12,00,000 taxable (maximum
    // ₹60,000), with marginal relief just above the limit; OLD regime:
    // ₹12,500 up to ₹5,00,000, no marginal relief. Unchanged by the Finance
    // Act 2026, so these are the FY 2026-27 values.
    rebateLimitAnnual: 1200000,
    rebateMaxAmount: 60000,
    rebateMarginalRelief: true,
    oldRebateLimitAnnual: 500000,
    oldRebateMaxAmount: 12500,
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
    // OLD regime has its own standard deduction (₹50,000) and slab schedule
    // (0% to ₹2.5L, 5% to ₹5L, 20% to ₹10L, 30% above). The slabs above are
    // the NEW-regime schedule; applying them to OLD-regime employees (the
    // previous behaviour) materially mis-withheld TDS for both regimes.
    oldStandardDeductionAnnual: 50000,
    oldSlabs: [
      { upToAnnualIncome: 250000, rate: 0 },
      { upToAnnualIncome: 500000, rate: 0.05 },
      { upToAnnualIncome: 1000000, rate: 0.2 },
      { upToAnnualIncome: Number.MAX_SAFE_INTEGER, rate: 0.3 },
    ],
    // Surcharge bands on total income (Finance Act). NEW regime tops out at
    // 25%; the OLD regime keeps the 37% band above ₹5Cr.
    surchargeSlabs: [
      { upToAnnualIncome: 5000000, rate: 0 },
      { upToAnnualIncome: 10000000, rate: 0.1 },
      { upToAnnualIncome: 20000000, rate: 0.15 },
      { upToAnnualIncome: Number.MAX_SAFE_INTEGER, rate: 0.25 },
    ],
    oldSurchargeSlabs: [
      { upToAnnualIncome: 5000000, rate: 0 },
      { upToAnnualIncome: 10000000, rate: 0.1 },
      { upToAnnualIncome: 20000000, rate: 0.15 },
      { upToAnnualIncome: 50000000, rate: 0.25 },
      { upToAnnualIncome: Number.MAX_SAFE_INTEGER, rate: 0.37 },
    ],
    marginalRelief: true,
    seniorBasicExemptionAnnual: 300000, // OLD regime, age 60+
    verySeniorBasicExemptionAnnual: 500000, // OLD regime, age 80+
  },
  gratuity: { enabled: true, provisionRate: 0.0481 }, // 4.81% of monthly basic — standard actuarial provision
  // Wages-50% PF floor (Code on Wages): percent FIXED at 50 in v1; the
  // toggle only switches the floor on/off. Disabled by default so shipped
  // configs price exactly as before this rule existed.
  wages50: { enabled: false },
  // Labour Welfare Fund: disabled by default with ZERO amounts so shipped
  // configs price exactly as before LWF existed. NO statutory amounts ship
  // (presets are intentionally empty, NEEDS-CA-VERIFICATION — see
  // statutory-presets.ts); a tenant enables it only with CA-advised amounts
  // in its own PayrollRule.config.lwf.
  lwf: { enabled: false, employeeMonthly: 0, employerMonthly: 0 },
  statutoryBonus: {
    enabled: true,
    eligibilityWageMonthly: 21000, // Payment of Bonus Act eligibility ceiling
    calculationWageCapMonthly: 7000, // per-month wage cap for the bonus base
    minRate: 0.0833, // statutory minimum 8.33%
    maxRate: 0.2, // up to 20% at employer discretion
  },
};

/**
 * Older/partial rule configs are upgraded per-section with defaults so reads
 * (and the engine) stay safe: a stored config missing whole sections or
 * individual fields falls back to defaults field-by-field instead of
 * crashing the engine on `config.pf.enabled`. Slabs are sorted ascending by
 * cap defensively — `ptFor`/`progressiveTax` assume ascending order, and a
 * hand-edited or legacy JSON config may not be sorted. Unknown keys are
 * preserved (spread first).
 */
export function normalizeRuleConfig(config: PayrollRuleConfig, financialYear?: string): PayrollRuleConfig {
  // Per-AY defaults: a rule effective in FY2024-25 fills missing fields from
  // that year's shipped preset instead of the current-year default. Stored
  // (tenant-published) values always win — presets only fill gaps.
  const preset = presetForFinancialYear(financialYear);
  const d: PayrollRuleConfig = preset
    ? {
        ...DEFAULT_PAYROLL_RULE_CONFIG,
        pf: preset.pf,
        esi: preset.esi,
        tds: { ...DEFAULT_PAYROLL_RULE_CONFIG.tds, ...preset.tds, chapterVIACaps: preset.chapterVIACaps },
      }
    : DEFAULT_PAYROLL_RULE_CONFIG;
  const pf = { ...d.pf, ...(config.pf ?? {}) };
  const esi = { ...d.esi, ...(config.esi ?? {}) };
  const professionalTax = {
    ...d.professionalTax,
    ...(config.professionalTax ?? {}),
    slabs: [...(config.professionalTax?.slabs ?? d.professionalTax.slabs)].sort(
      (a, b) => a.upToGrossMonthly - b.upToGrossMonthly
    ),
  };
  const tds = {
    ...d.tds,
    ...(config.tds ?? {}),
    slabs: [...(config.tds?.slabs ?? d.tds.slabs)].sort(
      (a, b) => a.upToAnnualIncome - b.upToAnnualIncome
    ),
    oldSlabs: [...(config.tds?.oldSlabs ?? d.tds.oldSlabs ?? [])].sort(
      (a, b) => a.upToAnnualIncome - b.upToAnnualIncome
    ),
    surchargeSlabs: [...(config.tds?.surchargeSlabs ?? d.tds.surchargeSlabs ?? [])].sort(
      (a, b) => a.upToAnnualIncome - b.upToAnnualIncome
    ),
    oldSurchargeSlabs: [...(config.tds?.oldSurchargeSlabs ?? d.tds.oldSurchargeSlabs ?? [])].sort(
      (a, b) => a.upToAnnualIncome - b.upToAnnualIncome
    ),
  };
  return {
    ...config,
    pf,
    esi,
    professionalTax,
    tds,
    gratuity: { ...d.gratuity, ...(config.gratuity ?? {}) },
    // Older stored configs have no wages50 section -> disabled (legacy PF base).
    wages50: { enabled: false, ...(d.wages50 ?? {}), ...(config.wages50 ?? {}) },
    // Older stored configs have no lwf section -> disabled with zero amounts
    // (no statutory preset ships to fill from — see statutory-presets.ts).
    lwf: {
      enabled: false,
      employeeMonthly: 0,
      employerMonthly: 0,
      ...(d.lwf ?? {}),
      ...(config.lwf ?? {}),
    },
    statutoryBonus: { ...d.statutoryBonus, ...(config.statutoryBonus ?? {}) },
  };
}
