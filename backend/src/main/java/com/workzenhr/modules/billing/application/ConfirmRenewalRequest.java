package com.workzenhr.modules.billing.application;

import jakarta.validation.constraints.NotBlank;

/**
 * Checkout confirmation for a renewal order: the three values Razorpay
 * checkout returns to the browser. The server re-verifies the signature and
 * re-reads the payment from the gateway before anything is marked paid.
 */
public record ConfirmRenewalRequest(
        @NotBlank String razorpayOrderId,
        @NotBlank String razorpayPaymentId,
        @NotBlank String razorpaySignature) {
}
