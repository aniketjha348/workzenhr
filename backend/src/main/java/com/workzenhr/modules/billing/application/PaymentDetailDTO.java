package com.workzenhr.modules.billing.application;

/**
 * Port of the {@code getPayment} return shape in
 * {@code services/payment.service.server.ts}: payment + tenant branding +
 * subscription + plan (subscription/plan null when the payment has none).
 */
public record PaymentDetailDTO(
        PaymentDTO payment,
        TenantBrandingDTO tenant,
        SubscriptionDTO subscription,
        PlanDTO plan) {
}
