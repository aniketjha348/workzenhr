package com.workzenhr.platform.tenant;

import java.time.ZoneId;
import java.util.Locale;
import java.util.Objects;

/**
 * Immutable, server-derived tenant identity for the current request.
 *
 * <p>Master prompt §5.1 (multi-tenancy non-negotiable): the tenant is ALWAYS
 * resolved on the server from the validated hostname / server-side domain
 * registry. A browser-supplied tenant id, slug, header, query parameter,
 * cookie or path segment is never authoritative and must never be used to
 * construct this record (see {@link HostTenantResolver}).
 *
 * <p>Field notes:
 * <ul>
 *   <li>{@code tenantId} — opaque server id (String, matching the tenant
 *       row id format used elsewhere). Server-derived only.</li>
 *   <li>{@code slug} — canonical tenant slug (lowercase, trimmed here).</li>
 *   <li>{@code host} — normalized hostname the tenant was resolved through
 *       (see {@link HostnameNormalizer}); trimmed/lowercased here.</li>
 *   <li>{@code timezone} — tenant timezone as a {@link ZoneId} (the tenant
 *       row stores the IANA id string, e.g. {@code Asia/Kolkata}; the
 *       registry implementation maps it with {@code ZoneId.of(...)}).</li>
 *   <li>{@code status} — opaque tenant status code carried verbatim
 *       (trimmed), e.g. {@code ACTIVE} / {@code SUSPENDED} / {@code DELETED}.
 *       Resolution maps host -&gt; tenant; the ACTIVE-only gate for
 *       authentication/writes is enforced by the auth/filter layer in a
 *       later wave, not here.</li>
 * </ul>
 *
 * <p>This record deliberately does NOT reuse any other module's tenant
 * entity; it is the foundation contract other modules consume.
 */
public record TenantContext(String tenantId, String slug, String host, ZoneId timezone, String status) {

    public TenantContext {
        tenantId = requireText(tenantId, "tenantId");
        slug = requireText(slug, "slug").toLowerCase(Locale.ROOT);
        host = requireText(host, "host").toLowerCase(Locale.ROOT);
        status = requireText(status, "status");
        timezone = Objects.requireNonNull(timezone, "timezone must not be null");
    }

    /** True when the carried status code is {@code ACTIVE} (case-insensitive). */
    public boolean active() {
        return "ACTIVE".equalsIgnoreCase(status);
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be null or blank");
        }
        return value.trim();
    }
}
