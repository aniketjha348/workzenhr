package com.workzenhr.modules.billing.application;

import java.math.BigDecimal;
import java.time.Instant;

/** Port of {@code PaymentDTO} in {@code types.ts}. */
public record PaymentDTO(
        String id,
        String tenantId,
        String tenantName,
        String tenantSlug,
        String invoiceNumber,
        BigDecimal amount,
        String currency,
        String status,
        String method,
        String provider,
        String providerRef,
        int periodMonth,
        int periodYear,
        String failureReason,
        Instant paidAt,
        Instant createdAt,
        Integer seats,
        String planName) {
}
