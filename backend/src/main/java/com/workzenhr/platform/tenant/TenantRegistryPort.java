package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Server-side tenant domain registry (port). Tenant identity is resolved
 * from the validated hostname through this registry — never from
 * browser-supplied identifiers (master prompt §5.1).
 *
 * <p>Contract:
 * <ul>
 *   <li>{@link #findByHost(String)} receives an <b>already-normalized</b>
 *       host (output of {@link HostnameNormalizer#normalize}); implementations
 *       may assume canonical form and must match host mappings exactly
 *       (tenant subdomains and verified custom domains alike).</li>
 *   <li>{@link #findBySlug(String)} receives a canonical tenant slug
 *       (lowercase, slug-shaped).</li>
 *   <li>Both return {@link Optional#empty()} for unknown mappings; they
 *       must not throw for a simple miss.</li>
 * </ul>
 *
 * <p><b>Implementation note / TODO:</b> the DB-backed implementation lands
 * when the tenant-domain registry entity is introduced. That implementation
 * will map the tenant row plus its domain rows to {@link TenantContext}
 * (including verified-custom-domain selection) and must NOT duplicate or
 * import another module's tenant entity here — the mapping lives behind
 * this port in the infrastructure layer of a later wave.
 *
 * <p>TODO (later wave): a {@code TenantDomainRegistry}-style mapping —
 * hostname (unique, normalized), tenant id, kind (subdomain/custom),
 * verified flag, canonical flag, certificate/status fields — enforced by
 * uniqueness constraints and verified-ownership challenges before a custom
 * domain can resolve. Until then {@link HostTenantResolver} works against
 * any implementation of this port (including test fakes).
 */
public interface TenantRegistryPort {

    /** Look up the tenant bound to an already-normalized hostname. */
    Optional<TenantContext> findByHost(String normalizedHost);

    /** Look up the tenant with the given canonical slug. */
    Optional<TenantContext> findBySlug(String slug);

    /**
     * Current status code of a tenant by server id ({@code ACTIVE},
     * {@code SUSPENDED}, {@code DELETED}), or empty when the tenant is
     * unknown. Used by background workers to re-verify tenant state before
     * running tenant-scoped work. Default is a miss so existing fakes and
     * test doubles compile unchanged.
     */
    default Optional<String> statusById(String tenantId) {
        return Optional.empty();
    }
}
