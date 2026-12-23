package com.workzenhr.modules.billing.application;

/**
 * Outcome of a tenant plan change.
 *
 * @param mode APPLIED (no payment needed), SCHEDULED (downgrade at period
 *             end) or PAYMENT_REQUIRED (hosted checkout to complete)
 * @param orderId gateway reference: Razorpay order id or payment-link id
 *                (null unless PAYMENT_REQUIRED)
 * @param checkoutUrl hosted gateway page to redirect to (PAYMENT_REQUIRED only)
 */
public record TenantBillingChangeResultDTO(
        String mode,
        TenantBillingSummaryDTO summary,
        String orderId,
        String checkoutUrl,
        String paymentId,
        String invoiceNumber,
        long amountPaise,
        String message) {
}
