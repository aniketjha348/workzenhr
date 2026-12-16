package com.workzenhr.modules.billing.application;

/**
 * Port of {@code PaymentListQuerySchema} ({@code validators/payment.schema.ts}).
 * {@code status} enum in TS: PAID | PENDING | FAILED | REFUNDED.
 */
public record PaymentListQueryDTO(String status, String search, String tenantId, int page, int pageSize) {
}
