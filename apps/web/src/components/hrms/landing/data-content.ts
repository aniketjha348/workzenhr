// ---------------- Pricing Plans ----------------
// Derived from src/lib/plans.ts — the same source the database seed and the
// runtime module gating use, so marketing copy can never drift from reality.
import { PLANS, MODULES } from "@/lib/plans"

export const PRICING_PLANS = PLANS.map((p) => ({
  key: p.code,
  name: p.name,
  description: p.description,
  monthly: p.priceMonthly,
  annual: p.priceAnnual / 12, // per-employee/month equivalent when billed annually
  maxEmployees: p.maxEmployees > 0 ? `Up to ${p.maxEmployees} employees` : "Unlimited employees",
  features: p.features,
  popular: Boolean(p.popular),
  cta: p.cta,
}))

/** Paid modules with their per-employee price — plans are bundles of these. */
export const PRICING_MODULES = MODULES.filter((m) => m.priceMonthly > 0)
