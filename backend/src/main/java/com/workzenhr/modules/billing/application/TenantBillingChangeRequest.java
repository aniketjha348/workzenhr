package com.workzenhr.modules.billing.application;

import jakarta.validation.constraints.NotBlank;

/** Tenant-initiated plan/seat/cycle change (server prices it, never the client). */
public record TenantBillingChangeRequest(
        @NotBlank String planKey,
        Integer seats,
        String billingCycle) {
}
