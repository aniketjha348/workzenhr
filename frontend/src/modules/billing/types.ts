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

// ---------------------------------------------------------------------------
// Tenant self-serve billing (Phase 2) - mirrors the backend records in
// com.workzenhr.modules.billing.application.
// ---------------------------------------------------------------------------

export interface TenantBillingSummaryDTO {
  subscriptionId: string;
  planId: string | null;
  planKey: string | null;
  planName: string | null;
  status: string;
  billingCycle: string;
  seats: number;
  startedAt: string | null;
  trialEndsAt: string | null;
  currentPeriodEnd: string | null;
  cancelledAt: string | null;
  cancelAtPeriodEnd: boolean;
  scheduledPlanKey: string | null;
  scheduledSeats: number | null;
  scheduledBillingCycle: string | null;
  graceEndsAt: string | null;
  activeEmployees: number;
  seatLimit: number | null;
  remainingSeats: number | null;
  gatewayConfigured: boolean;
  /** null = self-serve/legacy; MANUAL or COMPED = operator assignment, never a paid invoice. */
  assignmentSource: string | null;
}

export interface TenantBillingQuoteDTO {
  planKey: string;
  planName: string;
  billingCycle: string;
  seats: number;
  listAmountPaise: number;
  creditPaise: number;
  duePaise: number;
  currency: string;
  downgrade: boolean;
  blockedReason: string | null;
}

export interface TenantBillingPlanDTO {
  plan: PlanDTO;
  quote: TenantBillingQuoteDTO;
}

export interface TenantBillingChangeResultDTO {
  mode: "APPLIED" | "SCHEDULED" | "PAYMENT_REQUIRED";
  summary: TenantBillingSummaryDTO;
  orderId: string | null;
  checkoutUrl: string | null;
  paymentId: string | null;
  invoiceNumber: string | null;
  amountPaise: number;
  message: string;
}

export interface TenantBillingConfirmRequest {
  paymentLinkId: string;
  paymentLinkReferenceId: string;
  paymentLinkStatus: string;
  paymentId: string;
  signature: string;
}
