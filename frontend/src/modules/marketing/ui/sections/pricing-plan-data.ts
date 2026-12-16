import { monthlyPrice, paiseToRupees, yearlyPrice, type PlanPricing } from "@/modules/billing/calculators/pricing-core";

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

/** Legacy ₹/employee fields → canonical paise pricing (fallback rows). */
function legacyPricing(priceMonthly: number, priceYearly: number, maxEmployees: number): PlanPricing {
  return {
    pricingModel: "FIXED_PER_SEAT",
    perSeatMonthlyPaise: priceMonthly * 100,
    perSeatYearlyPaise: priceYearly * 100,
    includedSeats: 0,
    maxSeats: maxEmployees,
    annualPolicy: priceMonthly > 0 && priceYearly === priceMonthly * 10 ? "TWO_MONTHS_FREE" : "TWELVE_MONTHS",
    tiers: [],
  };
}

/** Shown whenever the plans API does not return a usable list. */
export const FALLBACK_PLANS: MarketingPlan[] = [
  {
    key: "starter",
    name: "Starter",
    description: "For small teams getting started",
    priceMonthly: 0,
    priceYearly: 0,
    maxEmployees: 10,
    pricing: legacyPricing(0, 0, 10),
    features: ["Employee management", "Attendance & leave", "Announcements", "Employee self-service"],
    isPopular: false,
  },
  {
    key: "professional",
    name: "Professional",
    description: "For growing companies",
    priceMonthly: 149,
    priceYearly: 1490,
    maxEmployees: 100,
    pricing: legacyPricing(149, 1490, 100),
    features: [
      "Everything in Starter",
      "Payroll & payslips",
      "Recruitment pipeline",
      "Performance reviews",
      "Documents & reports",
    ],
    isPopular: true,
  },
  {
    key: "business",
    name: "Business",
    description: "For scaling organizations",
    priceMonthly: 249,
    priceYearly: 2490,
    maxEmployees: 500,
    pricing: legacyPricing(249, 2490, 500),
    features: ["Everything in Professional", "Custom roles", "Advanced analytics", "Priority support"],
    isPopular: false,
  },
  {
    key: "enterprise",
    name: "Enterprise",
    description: "For large enterprises",
    priceMonthly: 499,
    priceYearly: 4990,
    maxEmployees: 100000,
    pricing: legacyPricing(499, 4990, 100000),
    features: [
      "Everything in Business",
      "Role-based access & audit exports",
      "Custom domain",
      "Dedicated success manager",
    ],
    isPopular: false,
  },
];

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
