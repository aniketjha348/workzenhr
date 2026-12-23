package com.workzenhr.modules.billing.application;

import java.time.Instant;

/**
 * Current tenant billing state for the self-serve Billing page: plan, cycle,
 * seats, period/trial dates, scheduled/cancel state and live usage.
 *
 * <p>Readable even when the subscription has expired (the billing path is
 * exempt from the subscription-access denial), so recovery is self-serve.
 *
 * @param assignmentSource null = self-serve/legacy; MANUAL or COMPED when an
 *                         operator assigned the plan (never a paid invoice)
 */
public record TenantBillingSummaryDTO(
        String subscriptionId,
        String planId,
        String planKey,
        String planName,
        String status,
        String billingCycle,
        int seats,
        Instant startedAt,
        Instant trialEndsAt,
        Instant currentPeriodEnd,
        Instant cancelledAt,
        boolean cancelAtPeriodEnd,
        String scheduledPlanKey,
        Integer scheduledSeats,
        String scheduledBillingCycle,
        Instant graceEndsAt,
        long activeEmployees,
        Integer seatLimit,
        Integer remainingSeats,
        boolean gatewayConfigured,
        String assignmentSource) {
}
