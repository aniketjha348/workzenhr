package com.workzenhr.platform.tenant;

import java.util.Objects;
import java.util.Optional;

/**
 * {@link TenantResolver} backed by {@link HostnameNormalizer} +
 * {@link TenantRegistryPort}. Resolution order (fail-closed):
 * <ol>
 *   <li>Normalize the raw host; malformed input (including null) is
 *       rejected as {@link TenantNotResolvedException} — the raw,
 *       unvalidated value is never echoed into the exception message.</li>
 *   <li>If an admin host is configured and the host is the admin host,
 *       reject immediately: tenant routes never run on the admin host
 *       (master prompt §5.1), even if the registry contained a mapping.</li>
 *   <li>Registry host lookup ({@code findByHost}) — covers tenant
 *       subdomains and verified custom domains.</li>
 *   <li>If a tenant suffix is configured, extract the slug via
 *       {@link HostnameNormalizer#tenantSlugFromHost} (apex, {@code www},
 *       reserved console labels and nested subdomains never yield a slug)
 *       and fall back to registry slug lookup.</li>
 *   <li>Otherwise throw {@link TenantNotResolvedException}.</li>
 * </ol>
 *
 * <p>The returned context is rebound to the normalized requested host so
 * {@link TenantContext#host()} always equals the host the tenant was
 * resolved through. Tenant <i>status</i> is carried through unchanged;
 * ACTIVE-only enforcement is the auth/filter layer's job in a later wave.
 *
 * <p>Configuration: {@code tenantSuffix} and {@code adminHost} are bare
 * hosts (e.g. {@code example.com}, {@code admin.example.com}), never
 * hardcoded here — deployment config supplies them. Null/blank means
 * "not configured"; a non-blank but malformed configured value fails fast
 * with {@link IllegalArgumentException} from the constructor.
 */
public final class HostTenantResolver implements TenantResolver {

    private final TenantRegistryPort registry;
    private final String tenantSuffix; // normalized, or null when unconfigured
    private final String adminHost; // normalized, or null when unconfigured

    /** Host-registry-only resolver (no slug fallback, no admin guard). */
    public HostTenantResolver(TenantRegistryPort registry) {
        this(registry, null, null);
    }

    /**
     * @param registry     tenant registry backing this resolver (required)
     * @param tenantSuffix bare tenant suffix domain, or null/blank when
     *                     slug fallback is disabled
     * @param adminHost    bare platform-admin host, or null/blank when no
     *                     admin guard is configured
     */
    public HostTenantResolver(TenantRegistryPort registry, String tenantSuffix, String adminHost) {
        this.registry = Objects.requireNonNull(registry, "registry must not be null");
        this.tenantSuffix = normalizeConfigHost(tenantSuffix, "tenantSuffix");
        this.adminHost = normalizeConfigHost(adminHost, "adminHost");
    }

    @Override
    public TenantContext resolve(String rawHost) {
        String normalizedHost;
        try {
            normalizedHost = HostnameNormalizer.normalize(rawHost);
        } catch (IllegalArgumentException e) {
            // Malformed host: fail closed without echoing the raw value.
            throw new TenantNotResolvedException("Tenant could not be resolved for the supplied host");
        }

        if (adminHost != null && HostnameNormalizer.isAdminHost(normalizedHost, adminHost)) {
            throw new TenantNotResolvedException(
                    "No tenant resolved for host '" + normalizedHost + "': admin host is not a tenant host");
        }

        Optional<TenantContext> byHost = registry.findByHost(normalizedHost);
        if (byHost.isPresent()) {
            return rebindToHost(byHost.get(), normalizedHost);
        }

        if (tenantSuffix != null) {
            Optional<String> slug = HostnameNormalizer.tenantSlugFromHost(normalizedHost, tenantSuffix, adminHost);
            if (slug.isPresent()) {
                Optional<TenantContext> bySlug = registry.findBySlug(slug.get());
                if (bySlug.isPresent()) {
                    return rebindToHost(bySlug.get(), normalizedHost);
                }
            }
        }

        throw new TenantNotResolvedException("No tenant resolved for host '" + normalizedHost + "'");
    }

    private static TenantContext rebindToHost(TenantContext context, String normalizedHost) {
        if (context.host().equals(normalizedHost)) {
            return context;
        }
        return new TenantContext(
                context.tenantId(), context.slug(), normalizedHost, context.timezone(), context.status());
    }

    private static String normalizeConfigHost(String value, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return HostnameNormalizer.normalize(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(field + " is not a valid bare host: " + value, e);
        }
    }
}
