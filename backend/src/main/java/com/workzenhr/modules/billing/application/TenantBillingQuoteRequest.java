package com.workzenhr.modules.billing.application;

/** Price-preview request; null fields fall back to the current subscription. */
public record TenantBillingQuoteRequest(String planKey, Integer seats, String billingCycle) {
}
