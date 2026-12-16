package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Resolves the tenant for an incoming request host.
 *
 * <p>The host argument is the raw request host (as received by the server,
 * behind trusted-proxy handling decided at the infrastructure layer — this
 * foundation does not trust forwarded-host headers itself). Implementations
 * normalize it server-side and consult the server-side registry; the result
 * is always server-derived, never taken from client input.
 */
public interface TenantResolver {

    /**
     * Resolve the tenant for {@code rawHost}.
     *
     * @return the server-derived tenant context, bound to the normalized host
     * @throws TenantNotResolvedException if the host is malformed, unknown,
     *                                    or not a tenant host (e.g. the
     *                                    platform-admin host)
     */
    TenantContext resolve(String rawHost);

    /** Non-throwing variant of {@link #resolve}: empty when unresolvable. */
    default Optional<TenantContext> tryResolve(String rawHost) {
        try {
            return Optional.of(resolve(rawHost));
        } catch (TenantNotResolvedException e) {
            return Optional.empty();
        }
    }
}
