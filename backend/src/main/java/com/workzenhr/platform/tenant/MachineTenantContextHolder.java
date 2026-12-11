package com.workzenhr.platform.tenant;

import java.util.Objects;
import java.util.Optional;

/**
 * Thread-local tenant identity for MACHINE-authenticated requests (Wave BF
 * biometric connector ingestion). Kept in {@code platform.tenant} so the
 * transaction manager (auth module) can read it without depending on the
 * attendance/biometric module — {@code platform.*} is foundation shared
 * by all modules.
 *
 * <p>The value is derived ONLY from a connector credential verified against
 * the database by {@code ConnectorAuthFilter}; it is never populated from
 * request parameters/headers. The filter always clears it in a finally
 * block. {@code TenantScopedTransactionManager.resolveBinding()} checks
 * this holder FIRST so machine requests get a TENANT-scoped binding
 * (workzenhr_app + set_config) instead of falling through to the platform
 * BYPASSRLS binding.
 */
public final class MachineTenantContextHolder {

    private static final ThreadLocal<String> CURRENT_TENANT = new ThreadLocal<>();
    private static final ThreadLocal<String> CURRENT_CONNECTOR = new ThreadLocal<>();

    private MachineTenantContextHolder() {
    }

    /** Bind the token-derived tenant + connector to the current thread. */
    public static void set(String tenantId, String connectorId) {
        CURRENT_TENANT.set(Objects.requireNonNull(tenantId, "tenantId must not be null"));
        CURRENT_CONNECTOR.set(connectorId);
    }

    /** The machine-derived tenant id, or empty when no machine context is bound. */
    public static Optional<String> tenantId() {
        return Optional.ofNullable(CURRENT_TENANT.get());
    }

    /** The machine-derived connector id, or empty when no machine context is bound. */
    public static Optional<String> connectorId() {
        return Optional.ofNullable(CURRENT_CONNECTOR.get());
    }

    /** Unbind both values. Always called by the authenticating filter in a finally. */
    public static void clear() {
        CURRENT_TENANT.remove();
        CURRENT_CONNECTOR.remove();
    }
}
