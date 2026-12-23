package com.workzenhr.modules.billing.application;

import java.util.Map;

/**
 * Hosted payment-link request (Razorpay {@code POST /payment_links/}). The
 * browser is redirected to the returned {@code short_url}, so no gateway
 * script is embedded and the Content Security Policy stays strict.
 *
 * @param amountPaise       amount in paise (gateway minimum 100)
 * @param currency          ISO currency, defaults to INR when blank
 * @param referenceId       our stable reference (max 40 chars at the gateway)
 * @param description       human-readable purpose shown on the hosted page
 * @param callbackUrl       where the gateway redirects after payment (may be null)
 * @param notes             gateway-side metadata (never secrets)
 * @param expireByEpochSeconds optional expiry, unix seconds (may be null)
 */
public record CreatePaymentLinkRequestDTO(
        long amountPaise,
        String currency,
        String referenceId,
        String description,
        String callbackUrl,
        Map<String, String> notes,
        Long expireByEpochSeconds) {
}
