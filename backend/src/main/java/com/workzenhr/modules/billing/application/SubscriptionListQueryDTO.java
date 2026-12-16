package com.workzenhr.modules.billing.application;

/**
 * Port of {@code SubscriptionListQuerySchema}
 * ({@code validators/subscription.schema.ts}). {@code status} enum in TS:
 * TRIAL | ACTIVE | PAST_DUE | CANCELLED. Kept as String to mirror Prisma.
 */
public record SubscriptionListQueryDTO(String status, String search, int page, int pageSize) {
}
