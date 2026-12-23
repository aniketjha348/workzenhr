package com.workzenhr.modules.billing.application;

/** One active catalog plan plus its live quote for this workspace. */
public record TenantBillingPlanDTO(PlanDTO plan, TenantBillingQuoteDTO quote) {
}
