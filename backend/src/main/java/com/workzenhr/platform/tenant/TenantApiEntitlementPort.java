package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Server-side tenant API entitlement decision. Implemented by billing and
 * consumed by the auth boundary so auth never depends on the billing module.
 *
 * <p>Policy order (billing adapter): resolve tenant -> validate subscription
 * lifecycle (trial/active/grace, expired/cancelled denied) -> require the
 * route's feature-gated catalog module in the tenant's entitlements -> deny
 * modules explicitly disabled by the platform-wide feature switches. Always-on
 * modules are only subject to the subscription lifecycle check.
 *
 * <p>Endpoints for always-on modules that embed data owned by feature-gated
 * modules (for example {@code /search} or {@code /overview}) call
 * {@link #denialForModule(String, String)} before reading each gated section
 * and fail closed when a denial is returned or the check is unavailable.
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

    /**
     * Returns a denial when workspace access or the named catalog module is
     * not entitled for the tenant. Always-on modules only require a valid
     * subscription lifecycle; feature-gated modules additionally need plan
     * inclusion and an enabled platform feature switch.
     *
     * <p>The default implementation delegates to {@link #denialFor} using the
     * canonical tenant API prefix for the module; the billing adapter
     * overrides it to reject module keys outside the catalog.
     */
    default Optional<Denial> denialForModule(String tenantId, String moduleKey) {
        if (moduleKey == null || moduleKey.isBlank()) {
            return Optional.of(new Denial("MODULE_NOT_RESOLVED", "A module key is required."));
        }
        return denialFor(tenantId, "/api/v1/tenant/" + moduleKey);
    }
}
