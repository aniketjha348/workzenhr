"use client";

// BILL-01 recovery states for the platform billing console.
//
// The backend settles a renewal exactly once, and only after the gateway
// confirms the payment (checkout signature confirmation or the Razorpay
// webhook). The console therefore cannot mark anything paid itself: these
// helpers create the server-priced payment order, surface the pending invoice
// and let the operator retry by creating a fresh order after a failure.
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { inr } from "@/shared/utils/format";

/** Response of POST /platform/subscriptions/{id}/renew/order. */
export interface RenewalOrder {
  orderId: string;
  amountPaise: number;
  currency: string;
  keyId: string;
  paymentId: string;
  invoiceNumber: string;
}

export interface CreateRenewalOrderVars {
  subscriptionId: string;
  /** The failed invoice that motivated the retry (drives per-row busy state). */
  paymentId?: string;
}

/** One place for the renewal order path so the UI cannot drift from the API. */
export function renewalOrderPath(subscriptionId: string): string {
  return `/api/v1/platform/subscriptions/${encodeURIComponent(subscriptionId)}/renew/order`;
}

/** Operator-facing summary of a created (still PENDING) renewal invoice. */
export function renewalOrderMessage(order: RenewalOrder): string {
  const amount = inr((order.amountPaise ?? 0) / 100);
  return `Invoice ${order.invoiceNumber} created for ${amount} (order ${order.orderId}). `
    + "Complete the payment in the gateway; the Razorpay webhook confirms it and extends the period automatically.";
}

/**
 * Why a failed invoice cannot be retried from the console, or null when it can
 * (the invoice is linked to a subscription, so a fresh renewal order is the
 * recovery path).
 */
export function paymentRetryHint(subscriptionId: string | null | undefined): string | null {
  return subscriptionId
    ? null
    : "This invoice has no linked subscription, so there is nothing to renew. Record the payment from the gateway console instead.";
}

/** Creates a server-priced renewal order and announces the pending invoice. */
export function useCreateRenewalOrder() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ subscriptionId }: CreateRenewalOrderVars) =>
      api.post<RenewalOrder>(renewalOrderPath(subscriptionId)),
    onSuccess: (order) => {
      toast.info(renewalOrderMessage(order));
      queryClient.invalidateQueries({ queryKey: ["platform", "payments"] });
      queryClient.invalidateQueries({ queryKey: ["platform", "subscriptions"] });
      queryClient.invalidateQueries({ queryKey: ["platform", "dashboard"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}
