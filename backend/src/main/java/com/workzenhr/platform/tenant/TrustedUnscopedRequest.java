package com.workzenhr.platform.tenant;

/**
 * Marks an HTTP request whose transaction intentionally starts before the
 * tenant is known and binds RLS inside the request (auth login/signup and
 * public careers/contractor/offer/preboarding endpoints call
 * {@code TenantRlsBinder.bindCurrentTransaction} after resolving the
 * credential). The marker is set only by {@code TenantResolutionFilter} for
 * those fixed route prefixes and cleared in its {@code finally}.
 *
 * <p>Any other HTTP request that reaches a transaction with no session, host
 * tenant or machine tenant fails closed in
 * {@code TenantScopedTransactionManager.resolveBinding} instead of silently
 * running with the platform BYPASSRLS binding.
 */
public final class TrustedUnscopedRequest {

    private static final ThreadLocal<Boolean> ACTIVE = new ThreadLocal<>();

    private TrustedUnscopedRequest() {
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
