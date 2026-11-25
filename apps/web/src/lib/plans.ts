// ---------------------------------------------------------------------------
// Plans & modules — SINGLE SOURCE OF TRUTH for pricing and module gating.
//
// Pricing model: every module has a per-employee/month price; a plan is a
// bundle of modules priced at exactly the sum of its modules (composable).
// The database seed (prisma/seed/plans.ts), the marketing site and the
// runtime gating all import from here so they can never drift.
//
// Market benchmark: Indian HRMS competitors charge ₹40–45/employee/month for
// HR + payroll. Professional matches that at ₹45; higher tiers add modules.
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
    tagline: "One-click payroll runs with EPF/ESI/PT/TDS, versioned statutory rules and digital payslips.",
    priceMonthly: 25,
    navKeys: ["payroll"],
  },
  {
    key: "attendancePro",
    name: "Shifts & Overtime",
    tagline: "Shift rosters, overtime policies and advanced attendance controls.",
    priceMonthly: 10,
    navKeys: [],
  },
  {
    key: "reports",
    name: "Reports & Audit Trail",
    tagline: "Headcount, attendance and payroll reports, CSV exports and immutable audit logs.",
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
  {
    key: "sso",
    name: "SSO & SCIM",
    tagline: "SAML/OIDC single sign-on and automated user provisioning.",
    priceMonthly: 10,
    navKeys: [],
  },
  {
    key: "care",
    name: "Dedicated Success & SLA",
    tagline: "Named success manager, priority implementation review and 99.9% uptime SLA.",
    priceMonthly: 14,
    navKeys: [],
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
    trialDays: 14,
    sortOrder: 2,
    features: [
      "Everything in Starter",
      "Payroll engine & payslips (EPF/ESI/PT/TDS)",
      "Versioned statutory rules & LOP proration",
      "Configurable salary structures",
      "Shift rosters & overtime policies",
      "Reports, CSV exports & audit trail",
      "Email support",
    ],
    popular: true,
    cta: "Start 14-day free trial",
  },
  {
    code: "BUSINESS",
    name: "Business",
    description: "Add recruitment and performance for scaling organizations.",
    modules: ["core", "payroll", "attendancePro", "reports", "recruitment", "performance"],
    priceMonthly: 75,
    priceAnnual: 750,
    maxEmployees: 0,
    trialDays: 14,
    sortOrder: 3,
    features: [
      "Everything in Professional",
      "Recruitment & applicant tracking",
      "Performance reviews, goals & OKRs",
      "Advanced analytics",
      "Priority support",
    ],
    cta: "Start 14-day free trial",
  },
  {
    code: "ENTERPRISE",
    name: "Enterprise",
    description: "Add enterprise security, provisioning and dedicated care.",
    modules: ["core", "payroll", "attendancePro", "reports", "recruitment", "performance", "sso", "care"],
    priceMonthly: 99,
    priceAnnual: 990,
    maxEmployees: 0,
    trialDays: 0,
    sortOrder: 4,
    features: [
      "Everything in Business",
      "SSO (SAML/OIDC) & SCIM provisioning",
      "Custom domain mapping",
      "Audit log exports & DPA",
      "Dedicated success manager",
      "99.9% uptime SLA",
    ],
    cta: "Talk to us",
  },
]

export function planByCode(code: string): PlanDef | undefined {
  return PLANS.find((p) => p.code === code)
}

/**
 * Modules a tenant can actually use right now.
 * - TRIALING subscriptions get the full product (trial of every module).
 * - Known plan codes get exactly their bundle.
 * - Unknown codes are platform-managed custom plans: keep all modules so a
 *   custom deal is never broken by the catalog.
 * - No plan at all: core only (fail safe, never lock out of basic HR).
 */
export function effectiveModulesForPlan(code: string | null | undefined, subscriptionStatus?: string | null): string[] {
  if (subscriptionStatus === "TRIALING") return [...ALL_MODULE_KEYS]
  if (subscriptionStatus && subscriptionStatus !== "ACTIVE") return ["core"]
  if (!code) return ["core"]
  const plan = planByCode(code)
  if (!plan) return [...ALL_MODULE_KEYS]
  return [...plan.modules]
}

/** Which module (if any) a permission requires. payroll:read stays ungated so
 * employees can always read their own historical payslips in ESS. */
const PERM_MODULE: Record<string, string> = {
  "payroll:manage": "payroll",
  "payroll:approve": "payroll",
  "recruitment:read": "recruitment",
  "recruitment:manage": "recruitment",
  "performance:read": "performance",
  "performance:manage": "performance",
  "reports:read": "reports",
  "audit:read": "reports",
}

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
 * without a payment.
 */
export function orderAmountForPlan(
  plan: { priceMonthly: number; priceAnnual: number },
  billingCycle: "MONTHLY" | "ANNUAL",
  seats: number,
): number {
  const perSeat = billingCycle === "ANNUAL" ? plan.priceAnnual : plan.priceMonthly
  return Math.round(perSeat * Math.max(1, seats))
}
