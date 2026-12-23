// Single source of truth for the offline plan catalog used by the marketing
// pricing page and the signup wizard when the live plans API is unreachable
// (or still loading). Mirrors the default catalog seeded by migration
// V39__seed_default_plans.sql (with V44's legacy price backfill and V47's
// zeroed included seats on paid plans): prices, included/max seats, annual
// policy, popularity and feature copy all match the database rows, so a
// fallback render cannot show pricing or feature lists that differ from what
// signup will actually charge/provision.
import type { AnnualPolicy, PlanPricing } from "./pricing-core";

export interface CanonicalFallbackPlan {
  key: string;
  name: string;
  description: string;
  /** Legacy whole-rupee fields kept for existing consumers. */
  priceMonthly: number;
  priceYearly: number;
  maxEmployees: number;
  features: string[];
  isPopular: boolean;
  pricing: PlanPricing;
}

/** Helper mirroring the V39/V44 row shape for FIXED_PER_SEAT plans. */
function pricing(
  perSeatMonthlyRupees: number,
  perSeatYearlyRupees: number,
  includedSeats: number,
  maxSeats: number,
  annualPolicy: AnnualPolicy
): PlanPricing {
  return {
    pricingModel: "FIXED_PER_SEAT",
    perSeatMonthlyPaise: perSeatMonthlyRupees * 100,
    perSeatYearlyPaise: perSeatYearlyRupees * 100,
    includedSeats,
    maxSeats,
    annualPolicy,
    tiers: [],
  };
}

export const PLAN_CATALOG_FALLBACK: readonly CanonicalFallbackPlan[] = [
  {
    key: "starter",
    name: "Starter",
    description: "Everything a small team needs to run HR records, attendance and leave.",
    priceMonthly: 0,
    priceYearly: 0,
    maxEmployees: 10,
    features: [
      "Core HR records",
      "Employee management",
      "Attendance & leave",
      "Announcements",
      "Employee self-service",
    ],
    isPopular: false,
    pricing: pricing(0, 0, 10, 10, "TWELVE_MONTHS"),
  },
  {
    key: "professional",
    name: "Professional",
    description: "Payroll, recruitment, performance and documents for a growing company.",
    priceMonthly: 149,
    priceYearly: 1490,
    maxEmployees: 100,
    features: [
      "Everything in Starter",
      "Payroll & payslips",
      "Recruitment pipeline",
      "Performance reviews",
      "Documents & reports",
    ],
    isPopular: true,
    pricing: pricing(149, 1490, 0, 100, "TWO_MONTHS_FREE"),
  },
  {
    key: "business",
    name: "Business",
    description: "Custom roles, advanced analytics and room for 500 employees.",
    priceMonthly: 249,
    priceYearly: 2490,
    maxEmployees: 500,
    features: [
      "Everything in Professional",
      "Custom roles",
      "Advanced analytics",
      "Department-level permissions",
      "Priority support",
    ],
    isPopular: false,
    pricing: pricing(249, 2490, 0, 500, "TWO_MONTHS_FREE"),
  },
  {
    key: "enterprise",
    name: "Enterprise",
    description: "Role-based access, audit exports, custom domain and dedicated success.",
    priceMonthly: 499,
    priceYearly: 4990,
    maxEmployees: 100000,
    features: [
      "Everything in Business",
      "Role-based access & audit exports",
      "Custom domain",
      "Dedicated success manager",
      "Custom employee tiers",
    ],
    isPopular: false,
    pricing: pricing(499, 4990, 0, 100000, "CUSTOM"),
  },
];
