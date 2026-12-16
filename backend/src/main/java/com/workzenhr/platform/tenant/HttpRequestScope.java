package com.workzenhr.platform.tenant;

/**
 * Marks a thread that is serving an HTTP request through {@code TenantResolutionFilter}.
 *
 * <p>This is intentionally narrower than {@code RequestContextHolder}: Spring's
 * test framework binds mock request attributes around test methods even when
 * no HTTP request exists. The marker is entered for every request in
 * {@code TenantResolutionFilter} and cleared in its {@code finally}, so direct
 * service calls (tests, schedulers, workers) keep the documented platform
 * fallback while unscoped HTTP transactions fail closed in
 * {@code TenantScopedTransactionManager}.
 */
public final class HttpRequestScope {

    private static final ThreadLocal<Boolean> ACTIVE = new ThreadLocal<>();

    private HttpRequestScope() {
    }

    public static void enter() {
        ACTIVE.set(Boolean.TRUE);
    }

    public static void exit() {
        ACTIVE.remove();
    }

    public static boolean isActive() {
        return Boolean.TRUE.equals(ACTIVE.get());
    }
}
