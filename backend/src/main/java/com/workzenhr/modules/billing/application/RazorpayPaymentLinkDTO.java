package com.workzenhr.modules.billing.application;

/**
 * Hosted payment-link facts returned by Razorpay: {@code id} is the
 * {@code plink_*} identifier stored on the pending invoice and
 * {@code shortUrl} is the hosted page the browser is redirected to.
 */
public record RazorpayPaymentLinkDTO(
        String id,
        String shortUrl,
        String status,
        long amountPaise,
        String referenceId) {
}
