"use client";

// Tenant self-serve billing data layer: query keys, hooks and the hosted
// checkout handoff. One place owns the API paths so the page cannot drift
// from the backend contract.
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { inr } from "@/shared/utils/format";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { ListResponse } from "@/shared/types/common.types";
import type {
  PaymentDTO,
  TenantBillingChangeResultDTO,
  TenantBillingConfirmRequest,
  TenantBillingPlanDTO,
  TenantBillingQuoteDTO,
  TenantBillingSummaryDTO,
} from "@/modules/billing/types";

/**
 * True only when every price field is zero. A plan priced just yearly is NOT
 * free, so the page never hides cancellation for it.
 */
export function isFreePlanEntry(entry: TenantBillingPlanDTO | undefined): boolean {
  const plan = entry?.plan;
  if (!plan) return false;
  return (plan.perSeatMonthlyPaise ?? 1) <= 0
    && (plan.perSeatYearlyPaise ?? 1) <= 0
    && plan.priceMonthly <= 0
    && plan.priceYearly <= 0;
}

/** Honest price label: a blocked/failed quote is never rendered as "Free". */
export function planPriceLabel(quote: TenantBillingQuoteDTO): string {
  if (quote.blockedReason) return "Unavailable";
  if (quote.listAmountPaise <= 0) return "Free";
  return `${inr(quote.listAmountPaise / 100)}/${quote.billingCycle === "YEARLY" ? "yr" : "mo"}`;
}

export const tenantBillingPaths = {
  summary: "/api/v1/tenant/billing/summary",
  plans: "/api/v1/tenant/billing/plans",
  quote: "/api/v1/tenant/billing/quote",
  change: "/api/v1/tenant/billing/change",
  cancel: "/api/v1/tenant/billing/cancel",
  resume: "/api/v1/tenant/billing/resume",
  confirm: "/api/v1/tenant/billing/confirm",
  invoices: (page: number, pageSize: number) =>
    `/api/v1/tenant/billing/invoices?page=${page}&pageSize=${pageSize}`,
};

export const tenantBillingKeys = {
  all: ["tenant", "billing"] as const,
  summary: () => [...tenantBillingKeys.all, "summary"] as const,
  plans: () => [...tenantBillingKeys.all, "plans"] as const,
  invoices: (page: number) => [...tenantBillingKeys.all, "invoices", page] as const,
  quote: (planKey: string, seats: number, billingCycle: string) =>
    [...tenantBillingKeys.all, "quote", planKey, seats, billingCycle] as const,
};

/**
 * Hosted gateway handoff. Redirecting (instead of embedding checkout.js)
 * keeps the Content Security Policy strict; tests spy on `start`.
 */
export const checkout = {
  start(url: string) {
    window.location.assign(url);
  },
};

/**
 * Refreshes the signed-in session after a billing change so plan modules and
 * permissions in the shell stop being stale. Never throws into the mutation.
 */
export const sessionSync = {
  refresh() {
    void useSessionStore.getState().refresh().catch(() => undefined);
  },
};

/** Payment-link callback values Razorpay appends to the return URL. */
export function readCheckoutReturn(
  query: Record<string, string>,
): TenantBillingConfirmRequest | null {
  const paymentLinkId = query.razorpay_payment_link_id;
  const paymentLinkReferenceId = query.razorpay_payment_link_reference_id;
  const paymentLinkStatus = query.razorpay_payment_link_status;
  const paymentId = query.razorpay_payment_id;
  const signature = query.razorpay_signature;
  if (!paymentLinkId || !paymentLinkReferenceId || !paymentLinkStatus || !paymentId || !signature) {
    return null;
  }
  return {
    paymentLinkId,
    paymentLinkReferenceId,
    paymentLinkStatus,
    paymentId,
    signature,
  };
}

export function useTenantBillingSummary() {
  return useQuery({
    queryKey: tenantBillingKeys.summary(),
    queryFn: () => api.get<TenantBillingSummaryDTO>(tenantBillingPaths.summary),
  });
}

export function useTenantBillingPlans() {
  return useQuery({
    queryKey: tenantBillingKeys.plans(),
    queryFn: () => api.get<TenantBillingPlanDTO[]>(tenantBillingPaths.plans),
  });
}

export function useTenantBillingInvoices(page: number, pageSize = 10) {
  return useQuery({
    queryKey: tenantBillingKeys.invoices(page),
    queryFn: () =>
      api.get<ListResponse<PaymentDTO>>(tenantBillingPaths.invoices(page, pageSize)),
  });
}

/** Live server quote for the selected plan/seats/cycle (disabled until a plan is picked). */
export function useTenantBillingQuote(
  planKey: string | null,
  seats: number,
  billingCycle: string,
) {
  return useQuery({
    queryKey: tenantBillingKeys.quote(planKey ?? "", seats, billingCycle),
    queryFn: () =>
      api.post<TenantBillingQuoteDTO>(tenantBillingPaths.quote, {
        planKey,
        seats,
        billingCycle,
      }),
    enabled: Boolean(planKey),
  });
}

export interface TenantPlanChangeVars {
  planKey: string;
  seats: number;
  billingCycle: string;
}

/**
 * Applies or starts a plan change. A `PAYMENT_REQUIRED` result redirects to
 * the hosted gateway page; anything else is already final (toast + refresh).
 */
export function useChangeTenantPlan(onSettled?: (result: TenantBillingChangeResultDTO) => void) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: TenantPlanChangeVars) =>
      api.post<TenantBillingChangeResultDTO>(tenantBillingPaths.change, vars),
    onSuccess: (result) => {
      queryClient.invalidateQueries({ queryKey: tenantBillingKeys.all });
      if (result.checkoutUrl) {
        checkout.start(result.checkoutUrl);
      } else {
        toast.success(result.message);
        sessionSync.refresh();
      }
      onSettled?.(result);
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

function useTenantBillingAction(
  path: string,
  successMessage: string,
) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: () => api.post<TenantBillingSummaryDTO>(path),
    onSuccess: () => {
      toast.success(successMessage);
      queryClient.invalidateQueries({ queryKey: tenantBillingKeys.all });
      sessionSync.refresh();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useCancelTenantPlan() {
  return useTenantBillingAction(
    tenantBillingPaths.cancel,
    "Cancellation scheduled for the end of your period.");
}

export function useResumeTenantPlan() {
  return useTenantBillingAction(tenantBillingPaths.resume, "Your plan continues.");
}

/** Settles a gateway return; the server verifies the signature and amount. */
export function useConfirmTenantPayment(onConfirmed?: () => void) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (request: TenantBillingConfirmRequest) =>
      api.post<TenantBillingSummaryDTO>(tenantBillingPaths.confirm, request),
    onSuccess: () => {
      toast.success("Payment confirmed. Your plan is updated.");
      queryClient.invalidateQueries({ queryKey: tenantBillingKeys.all });
      sessionSync.refresh();
      onConfirmed?.();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}
