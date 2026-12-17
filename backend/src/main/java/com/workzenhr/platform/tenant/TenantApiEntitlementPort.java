package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Server-side tenant API entitlement decision. Implemented by billing and
 * consumed by the auth boundary so auth never depends on the billing module.
 */
public interface TenantApiEntitlementPort {

    record Denial(String code, String message) {
    }

    /**
     * Returns a denial when the tenant subscription or the module associated
     * with this tenant API path does not allow access. Empty means this request
     * is not plan-gated or is currently entitled.
     */
    Optional<Denial> denialFor(String tenantId, String requestPath);
}
