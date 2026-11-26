// ---------------------------------------------------------------------------
// Plans & modules — SINGLE SOURCE OF TRUTH for pricing and module gating.
//
// Pricing model: every module has a per-employee/month price; a plan is a
// bundle of modules priced at exactly the sum of its modules (composable).
// The database seed (prisma/seed/plans.ts), the marketing site and the
// runtime gating all import from here so they can never drift.
//
// HONESTY RULE: a module may only be sold if the product actually delivers it.
// SSO/SCIM and a managed "success & SLA" module were previously listed and are
// deliberately absent — they are not implemented. Re-add them only when the
// feature ships and `moduleForNavKey`/`moduleForPermission` can enforce them.
//
// Market benchmark: Indian HRMS competitors charge ₹40–45/employee/month for
// HR + payroll. Professional matches that at ₹45; Business adds talent modules.
// ---------------------------------------------------------------------------

export interface ModuleDef {
  key: string
  name: string
  tagline: string
  /** Per employee per month, INR. Core is free. */
  priceMonthly: number
  /** Tenant-app nav keys this module unlocks (empty = capability, not a page). */
  navKeys: string[]
}

export const TRIAL_DAYS = 0

export const MODULES: ModuleDef[] = [
  {
    key: "core",
    name: "Core HR & Self-Service",
    tagline: "Employee records, org chart, attendance, leave, documents, announcements and ESS.",
    priceMonthly: 0,
    navKeys: ["dashboard", "ess", "employees", "org", "attendance", "leave", "announcements", "documents", "team", "settings", "notifications"],
  },
  {
    key: "payroll",
    name: "Payroll & Compliance",
    tagline: "Payroll runs with EPF/ESI/PT/TDS, versioned statutory rules, payslips and statutory exports.",
    priceMonthly: 25,
    navKeys: ["payroll"],
  },
  {
    key: "attendancePro",
    name: "Shifts & Overtime",
    tagline: "Shift timings, grace periods, overtime tracking and advanced attendance controls.",
    priceMonthly: 10,
    navKeys: [],
  },
  {
    key: "reports",
    name: "Reports & Audit Trail",
    tagline: "Headcount, attendance and payroll reports, CSV exports and audit logs.",
    priceMonthly: 10,
    navKeys: ["reports", "audit"],
  },
  {
    key: "recruitment",
    name: "Recruitment ATS",
    tagline: "Job openings, candidate pipelines, interviews and offer tracking.",
    priceMonthly: 15,
    navKeys: ["recruitment"],
  },
  {
    key: "performance",
    name: "Performance & OKRs",
    tagline: "Review cycles, goals, OKRs and continuous feedback.",
    priceMonthly: 15,
    navKeys: ["performance"],
  },
]

export const ALL_MODULE_KEYS = MODULES.map((m) => m.key)

export interface PlanDef {
  code: string
  name: string
  description: string
  modules: string[]
  /** Per employee per month, INR — always the sum of the module prices. */
  priceMonthly: number
  /** Per employee per year, INR — 10× monthly (2 months free). */
  priceAnnual: number
  /** 0 = unlimited. */
  maxEmployees: number
  trialDays: number
  sortOrder: number
  features: string[]
  popular?: boolean
  cta: string
}

export const PLANS: PlanDef[] = [
  {
    code: "STARTER",
    name: "Starter",
    description: "Core HR and self-service for small teams — free forever.",
    modules: ["core"],
    priceMonthly: 0,
    priceAnnual: 0,
    maxEmployees: 10,
    trialDays: 0,
    sortOrder: 1,
    features: [
      "Employee records & org chart",
      "Daily attendance & leave management",
      "Employee self-service (web + mobile)",
      "Documents, holidays & announcements",
      "Up to 10 employees",
      "Community support",
    ],
    cta: "Start free",
  },
  {
    code: "PROFESSIONAL",
    name: "Professional",
    description: "Add compliant Indian payroll, shifts and reporting — market-parity pricing.",
    modules: ["core", "payroll", "attendancePro", "reports"],
    priceMonthly: 45,
    priceAnnual: 450,
    maxEmployees: 0,
    trialDays: TRIAL_DAYS,
    sortOrder: 2,
    features: [
      "Everything in Starter",
      "Payroll engine & payslips (EPF/ESI/PT/TDS)",
      "Versioned statutory rules & LOP proration",
      "Configurable salary structures",
      "Shift timings, grace periods & overtime tracking",
      "Reports, CSV exports & audit trail",
      "GST invoices & email support",
    ],
    popular: true,
    cta: "Choose Professional",
  },
  {
    code: "BUSINESS",
    name: "Business",
    description: "Add recruitment and performance for scaling organizations.",
    modules: ["core", "payroll", "attendancePro", "reports", "recruitment", "performance"],
    priceMonthly: 75,
    priceAnnual: 750,
    maxEmployees: 0,
    trialDays: TRIAL_DAYS,
    sortOrder: 3,
    features: [
      "Everything in Professional",
      "Recruitment & applicant tracking",
      "Performance reviews, goals & OKRs",
      "Headcount, attrition & payroll analytics",
      "Priority support",
    ],
    cta: "Choose Business",
  },
]

export function planByCode(code: string): PlanDef | undefined {
  return PLANS.find((p) => p.code === code)
}

/**
 * True when a plan's module bundle is owned by this file (the catalog) rather
 * than by the Plan row in the database. The admin UI must show this: editing
 * modules for a catalog plan has no runtime effect.
 */
export function isCatalogPlan(code: string | null | undefined): boolean {
  return Boolean(code && planByCode(code))
}

/**
 * Validate a stored/custom module bundle: keep only known keys, always include
 * core (never lock a tenant out of basic HR), dedupe. Empty/invalid → core-only.
 */
export function parsePlanModules(raw: unknown): string[] {
  let parsed: unknown = raw
  if (typeof raw === "string") {
    try {
      parsed = JSON.parse(raw)
    } catch {
      return ["core"]
    }
  }
  const list = Array.isArray(parsed) ? parsed.filter((k): k is string => typeof k === "string" && ALL_MODULE_KEYS.includes(k)) : []
  return [...new Set(["core", ...list])]
}

/**
 * Modules a tenant can actually use right now.
 * - TRIALING subscriptions (legacy/platform-managed only) get the full product.
 * - Known plan codes get exactly their bundle.
 * - Unknown (custom) codes use the modules declared on the plan row; a plan
 *   that declares nothing gets core only — fail safe, never all-modules.
 * - No plan at all: core only (fail safe, never lock out of basic HR).
 */
export function effectiveModulesForPlan(code: string | null | undefined, subscriptionStatus?: string | null, dbModules?: unknown): string[] {
  if (subscriptionStatus === "TRIALING") return [...ALL_MODULE_KEYS]
  if (subscriptionStatus && subscriptionStatus !== "ACTIVE") return ["core"]
  if (!code) return ["core"]
  const plan = planByCode(code)
  if (!plan) return parsePlanModules(dbModules)
  return [...plan.modules]
}

/**
 * Which module (if any) a permission requires.
 *
 * payroll:read is the ORGANISATION-wide payroll permission and is gated by the
 * payroll module. Employees reading their own payslip use payroll:self:read,
 * which stays ungated so self-service survives on the free plan.
 */
const PERM_MODULE: Record<string, string> = {
  "payroll:read": "payroll",
  "payroll:manage": "payroll",
  "payroll:approve": "payroll",
  "recruitment:read": "recruitment",
  "recruitment:manage": "recruitment",
  "performance:read": "performance",
  "performance:manage": "performance",
  "reports:read": "reports",
  "audit:read": "reports",
}

/** Permission keys that carry a billing gate. Exposed so a test can lock it down. */
export const PERM_MODULE_KEYS: string[] = Object.keys(PERM_MODULE)

export function moduleForPermission(perm: string): string | null {
  return PERM_MODULE[perm] ?? null
}

/** Nav key → module, for client-side gating in the tenant shell. */
export function moduleForNavKey(navKey: string): string | null {
  for (const m of MODULES) {
    if (m.navKeys.includes(navKey) && m.key !== "core") return m.key
  }
  return null
}

/** Lowest plan that includes a module — used for upgrade hints. */
export function cheapestPlanWithModule(moduleKey: string): PlanDef | undefined {
  return PLANS.find((p) => p.modules.includes(moduleKey))
}

/**
 * Server-side order amount in whole INR: per-employee price × active seats.
 * Never trust a client-supplied amount. A workspace always pays for at least
 * one seat; a ₹0 result means the target plan is free and should be applied
 * without a payment. This is the PRE-TAX amount — GST is added by gst.ts.
 */
export function orderAmountForPlan(
  plan: { priceMonthly: number; priceAnnual: number },
  billingCycle: "MONTHLY" | "ANNUAL",
  seats: number,
): number {
  const perSeat = billingCycle === "ANNUAL" ? plan.priceAnnual : plan.priceMonthly
  return Math.round(perSeat * Math.max(1, seats))
}

/**
 * Maximum total INR (inclusive of GST) accepted via online Razorpay checkout.
 * Orders above this threshold are handled via direct contact/assisted billing.
 */
export const MAX_ONLINE_PAYMENT_INR = 100_000

export function exceedsOnlinePaymentLimit(totalInr: number): boolean {
  return totalInr > MAX_ONLINE_PAYMENT_INR
}
