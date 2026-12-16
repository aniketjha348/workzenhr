package com.workzenhr.platform.tenant;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Tenant-aware business dates ("today" in the workspace's own timezone)
 * for modules that default dates or evaluate date windows.
 *
 * <p>Resolution order:
 * <ol>
 *   <li>the bound {@link TenantContextHolder} timezone when its tenant id
 *       matches the requested tenant (or no tenant id is given);</li>
 *   <li>the supplied clock's zone (tests / background work);</li>
 *   <li>the JVM system zone — the legacy {@code LocalDate.now()} behaviour.</li>
 * </ol>
 * A UTC+5:30 workspace therefore no longer sees yesterday's date until 05:30
 * local time on a UTC host, while unit tests and background jobs without a
 * bound tenant keep their existing clock semantics.
 */
public final class TenantDates {

    private TenantDates() {
    }

    /** Zone used for business dates of {@code tenantId} (never null). */
    public static ZoneId zoneFor(String tenantId, Clock clock) {
        try {
            var bound = TenantContextHolder.get();
            if (bound.isPresent() && bound.get().timezone() != null) {
                String boundTenant = bound.get().tenantId();
                if (tenantId == null || tenantId.isBlank()
                        || tenantId.equals(boundTenant)) {
                    return bound.get().timezone();
                }
            }
        } catch (RuntimeException ignored) {
            // No bound context (tests/background) — fall through to the clock zone.
        }
        return clock == null ? ZoneId.systemDefault() : clock.getZone();
    }

    /** Current business date for {@code tenantId} using the given clock (nullable). */
    public static LocalDate today(String tenantId, Clock clock) {
        Clock base = clock == null ? Clock.systemDefaultZone() : clock;
        return LocalDate.now(base.withZone(zoneFor(tenantId, base)));
    }

    /** Current business date for {@code tenantId} using the system clock. */
    public static LocalDate today(String tenantId) {
        return today(tenantId, null);
    }
}
