package com.workzenhr.modules.billing.application;

import jakarta.validation.constraints.NotBlank;

/**
 * Payment-link callback values Razorpay appends to the return URL. The
 * signature binds the link id, our reference id, the link status and the
 * payment id; the server re-reads the payment from the gateway before
 * settling anything.
 */
public record TenantBillingConfirmRequest(
        @NotBlank String paymentLinkId,
        @NotBlank String paymentLinkReferenceId,
        @NotBlank String paymentLinkStatus,
        @NotBlank String paymentId,
        @NotBlank String signature) {
}
