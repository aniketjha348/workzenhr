package com.workzenhr.modules.billing.application;

/**
 * Server-priced renewal checkout: the gateway order plus the PENDING invoice
 * row created for it. The browser only ever sees this (never a client price);
 * confirmation must present the gateway signature for the same order.
 */
public record RenewalOrderDTO(
        String orderId,
        long amountPaise,
        String currency,
        String keyId,
        String paymentId,
        String invoiceNumber) {
}
