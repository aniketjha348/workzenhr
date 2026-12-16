package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantRegistryPort;
import org.springframework.stereotype.Component;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * DB-backed {@link TenantRegistryPort} over the platformadmin-owned
 * {@link Tenant} row (master prompt §5.1: tenant resolved from the
 * server-side domain registry, never from browser-supplied ids).
 *
 * <p>Direction note: this adapter lives in {@code platformadmin} precisely
 * so it may import both the tenant foundation port and the platformadmin
 * entity/repository. The tenant foundation itself must never import
 * platformadmin (or any business module).
 *
 * <p>Mapping (entity -&gt; {@link TenantContext}):
 * <ul>
 *   <li>{@code tenantId} = entity id; {@code slug} = entity slug;
 *       {@code status} = entity status verbatim (no ACTIVE filtering here —
 *       status enforcement is the auth/filter layer's job in a later wave).</li>
 *   <li>{@code host} for {@link #findByHost}: the queried (already
 *       normalized) host, i.e. the verified custom domain the request
 *       arrived on. {@code HostTenantResolver} rebinds it to the normalized
 *       request host anyway.</li>
 *   <li>{@code host} for {@link #findBySlug}: the entity's custom domain
 *       when set, otherwise the slug itself (canonical host is decided by
 *       the resolver's rebinding; this is the port-level default).</li>
 *   <li>{@code timezone} = {@code ZoneId.of(entity timezone)}, with
 *       {@code UTC} fallback on null/blank/invalid values. Rationale: a
 *       corrupt legacy timezone string must not break tenant resolution
 *       for every request to that tenant; the fallback is deterministic
 *       and documented here rather than silently varying.</li>
 * </ul>
 *
 * <p>Lookup notes:
 * <ul>
 *   <li>{@link #findByHost} is an exact match on {@code custom_domain} for
 *       the normalized host (supplied by {@code HostnameNormalizer} via the
 *       resolver; trimming/lowercasing here is defensive only). Tenant
 *       subdomain hosts ({@code {slug}.example.com}) are deliberately NOT
 *       matched here — there is no subdomain column on the tenant row;
 *       {@code HostTenantResolver} extracts the slug from the configured
 *       suffix and resolves via {@link #findBySlug} instead.</li>
 *   <li>{@code domainVerified} is deliberately NOT consulted in this wave:
 *       this wiring is non-blocking (the resolution filter never rejects a
 *       request), and verified-custom-domain enforcement belongs to the
 *       later enforcement wave (§5.1). The flag remains on the entity for
 *       that wave to gate on.</li>
 *   <li>Null/blank lookup keys are a miss ({@link Optional#empty()}), never
 *       an exception, per the port contract.</li>
 * </ul>
 */
@Component
public class TenantRegistryAdapter implements TenantRegistryPort {

    private static final ZoneId FALLBACK_ZONE = ZoneId.of("UTC");

    private final TenantRepository tenantRepository;

    public TenantRegistryAdapter(TenantRepository tenantRepository) {
        this.tenantRepository = Objects.requireNonNull(tenantRepository, "tenantRepository must not be null");
    }

    @Override
    public Optional<TenantContext> findByHost(String normalizedHost) {
        if (normalizedHost == null || normalizedHost.isBlank()) {
            return Optional.empty();
        }
        String host = normalizedHost.trim().toLowerCase(Locale.ROOT);
        // Wave AE gate: only DNS-verified custom domains resolve by host; unverified = miss (slug path unaffected).
        return tenantRepository.findByCustomDomain(host)
                .filter(Tenant::isDomainVerified)
                .map(entity -> toContext(entity, host));
    }

    @Override
    public Optional<TenantContext> findBySlug(String slug) {
        if (slug == null || slug.isBlank()) {
            return Optional.empty();
        }
        String canonicalSlug = slug.trim().toLowerCase(Locale.ROOT);
        return tenantRepository.findBySlug(canonicalSlug)
                .map(entity -> toContext(entity, hostForSlugLookup(entity)));
    }

    private static String hostForSlugLookup(Tenant entity) {
        String customDomain = entity.getCustomDomain();
        if (customDomain != null && !customDomain.isBlank()) {
            return customDomain.trim();
        }
        return entity.getSlug();
    }

    private static TenantContext toContext(Tenant entity, String host) {
        return new TenantContext(
                entity.getId(),
                entity.getSlug(),
                host,
                resolveTimezone(entity.getTimezone()),
                entity.getStatus());
    }

    @Override
    public Optional<String> statusById(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return Optional.empty();
        }
        return tenantRepository.findById(tenantId)
                .map(Tenant::getStatus)
                .filter(status -> status != null && !status.isBlank());
    }

    private static ZoneId resolveTimezone(String rawTimezone) {
        if (rawTimezone == null || rawTimezone.isBlank()) {
            return FALLBACK_ZONE;
        }
        try {
            return ZoneId.of(rawTimezone.trim());
        } catch (DateTimeException e) {
            return FALLBACK_ZONE;
        }
    }
}
