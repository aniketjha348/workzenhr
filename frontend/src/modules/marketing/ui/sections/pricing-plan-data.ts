import { monthlyPrice, paiseToRupees, yearlyPrice, type PlanPricing } from "@/modules/billing/calculators/pricing-core";
import { PLAN_CATALOG_FALLBACK } from "@/modules/billing/calculators/plan-catalog-fallback";

export interface MarketingPlan {
  key: string;
  name: string;
  description: string;
  priceMonthly: number;
  priceYearly: number;
  maxEmployees: number;
  features: string[];
  isPopular: boolean;
  /** Canonical pricing (public API) used for live seat-based quotes. */
  pricing: PlanPricing;
}

/** Shown whenever the plans API does not return a usable list. Derived from the
 * canonical fallback catalog (mirrors V39 seed / V44 backfill) so the offline
 * pricing view never drifts from what signup provisions. */
export const FALLBACK_PLANS: MarketingPlan[] = PLAN_CATALOG_FALLBACK.map((plan) => ({
  key: plan.key,
  name: plan.name,
  description: plan.description,
  priceMonthly: plan.priceMonthly,
  priceYearly: plan.priceYearly,
  maxEmployees: plan.maxEmployees,
  pricing: plan.pricing,
  features: [...plan.features],
  isPopular: plan.isPopular,
}));

export const PLAN_ORDER: Record<string, number> = {
  starter: 0,
  professional: 1,
  business: 2,
  enterprise: 3,
};

export type BillingCycle = "monthly" | "annual";

export type PlanQuote =
  | { kind: "free" }
  | { kind: "priced"; totalRupees: number; effectivePerSeat: number }
  | { kind: "overLimit"; maxSeats: number }
  | { kind: "invalid"; legacyRupees: number };

/** Live seat-based quote for a plan (canonical pricing-core maths). */
export function planQuote(plan: MarketingPlan, cycle: BillingCycle, seats: number): PlanQuote {
  const outcome = cycle === "monthly" ? monthlyPrice(plan.pricing, seats) : yearlyPrice(plan.pricing, seats);
  if (!outcome.ok) {
    return outcome.code === "SEAT_LIMIT"
      ? { kind: "overLimit", maxSeats: plan.pricing.maxSeats }
      : { kind: "invalid", legacyRupees: cycle === "monthly" ? plan.priceMonthly : plan.priceYearly };
  }
  if (outcome.amountPaise === 0) return { kind: "free" };
  return {
    kind: "priced",
    totalRupees: paiseToRupees(outcome.amountPaise),
    effectivePerSeat: paiseToRupees(outcome.effectivePerSeatPaise),
  };
}

/** Canonical pricing from an API row, falling back to legacy ₹ fields. */
function normalizePricing(row: Record<string, unknown>): PlanPricing {
  const num = (v: unknown, dflt: number) => (typeof v === "number" && Number.isFinite(v) ? v : dflt);
  const legacyMonthly = num(row.priceMonthly, 0);
  const legacyYearly = num(row.priceYearly, 0);
  const legacyMax = num(row.maxEmployees, 100000);
  const tiersRaw = Array.isArray(row.tiers) ? row.tiers : [];
  const tiers = tiersRaw
    .filter((t): t is Record<string, unknown> => !!t && typeof t === "object")
    .map((t) => ({
      fromSeats: num(t.fromSeats, 1),
      toSeats: t.toSeats === null || t.toSeats === undefined ? null : num(t.toSeats, 0),
      perSeatMonthlyPaise: num(t.perSeatMonthlyPaise, 0),
    }));
  return {
    pricingModel: row.pricingModel === "GRADUATED_TIERS" ? "GRADUATED_TIERS" : "FIXED_PER_SEAT",
    perSeatMonthlyPaise: num(row.perSeatMonthlyPaise, legacyMonthly * 100),
    perSeatYearlyPaise: num(row.perSeatYearlyPaise, legacyYearly * 100),
    includedSeats: num(row.includedSeats, 0),
    maxSeats: Math.max(1, num(row.maxSeats, legacyMax)),
    annualPolicy:
      row.annualPolicy === "TWO_MONTHS_FREE" || row.annualPolicy === "CUSTOM"
        ? row.annualPolicy
        : "TWELVE_MONTHS",
    tiers,
  };
}

/** Defensive mapping of an API row into the shape this section renders. */
export function normalizePlan(row: unknown): MarketingPlan | null {
  if (!row || typeof row !== "object") return null;
  const plan = row as Partial<MarketingPlan> & { features?: unknown };
  if (typeof plan.key !== "string" || typeof plan.name !== "string") return null;
  return {
    key: plan.key,
    name: plan.name,
    description: typeof plan.description === "string" ? plan.description : "",
    priceMonthly: typeof plan.priceMonthly === "number" ? plan.priceMonthly : 0,
    priceYearly: typeof plan.priceYearly === "number" ? plan.priceYearly : 0,
    maxEmployees: typeof plan.maxEmployees === "number" ? plan.maxEmployees : 100000,
    pricing: normalizePricing(plan as Record<string, unknown>),
    features: Array.isArray(plan.features)
      ? plan.features.filter((feature): feature is string => typeof feature === "string")
      : [],
    isPopular: plan.isPopular === true,
  };
}
