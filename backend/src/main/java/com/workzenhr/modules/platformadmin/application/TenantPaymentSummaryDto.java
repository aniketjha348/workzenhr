package com.workzenhr.modules.platformadmin.application;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Billing-owned payment projected into tenant detail (recent payments).
 * SUMMARY projection only — no Payment entity is duplicated here (billing owns it).
 */
public record TenantPaymentSummaryDto(
        String id,
        String tenantId,
        String invoiceNumber,
        BigDecimal amount,
        String currency,
        String status,
        String method,
        String provider,
        String providerRef,
        Integer periodMonth,
        Integer periodYear,
        String failureReason,
        Instant paidAt,
        Instant createdAt,
        Integer seats,
        String planName) {
}
