// Billing module DTOs (split from `@/lib/types` per plan §6 — the Platform
// section's Plan/Subscription/Payment interfaces move here verbatim;
// `@/lib/types` is not edited in this wave and its copies are deleted when
// the types split lands in W23).

export interface PlanDTO {
  id: string;
  key: string;
  name: string;
  description: string;
  priceMonthly: number;
  priceYearly: number;
  maxEmployees: number;
  features: string[]; // parsed
  isActive: boolean;
  isPopular: boolean;
  sortOrder: number;
  // Phase 2-4 pricing/entitlement fields (optional so older producers compile).
  pricingModel?: string;
  perSeatMonthlyPaise?: number;
  perSeatYearlyPaise?: number;
  includedSeats?: number;
  maxSeats?: number;
  annualPolicy?: string;
  tiers?: { fromSeats: number; toSeats: number | null; perSeatMonthlyPaise: number }[];
  // NULL = uninitialized (legacy fallback applies); explicit list = owned terms.
  modules?: string[] | null;
  modulesInitialized?: boolean;
  version?: number;
}

export interface SubscriptionDTO {
  id: string;
  tenantId: string;
  tenantName: string;
  tenantSlug: string;
  planId: string;
  planName: string;
  planKey: string;
  status: string;
  billingCycle: string;
  seats: number;
  startedAt: string;
  trialEndsAt: string | null;
  currentPeriodEnd: string;
  cancelledAt: string | null;
}

export interface PaymentDTO {
  id: string;
  tenantId: string;
  tenantName: string;
  tenantSlug: string;
  invoiceNumber: string;
  amount: number;
  currency: string;
  status: string;
  method: string;
  provider: string;
  providerRef: string | null;
  periodMonth: number;
  periodYear: number;
  failureReason: string | null;
  paidAt: string | null;
  createdAt: string;
  seats?: number;
  planName?: string;
}
