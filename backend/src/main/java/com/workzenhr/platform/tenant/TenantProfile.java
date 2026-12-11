package com.workzenhr.platform.tenant;

import java.util.List;

/**
 * Server-read tenant facts used by modules that must render or apply the
 * workspace's own configuration instead of trusting client-supplied values.
 *
 * <p>Display facts (letter PDFs, onboarding): {@code name}, {@code industry},
 * {@code about} — may be {@code null} when the workspace never filled them in.
 *
 * <p>Leave-policy facts (Wave W): {@code weeklyOffDays} (0=Sun..6=Sat),
 * {@code timezone} (IANA id; the DB row carries the same value
 * {@link TenantContext#timezone()} carries), {@code leaveYearType}
 * (CALENDAR | FINANCIAL | CUSTOM), {@code leaveYearStartMonth} (1..12) and
 * {@code allowCrossYearLeave}. These mirror the tenant row exactly as stored;
 * normalization (dedup/sort/range) stays with the consuming service, as in TS.
 * Any of them may be {@code null} when a profile source (e.g. a test fake)
 * does not supply policy data — consumers must fall back to their documented
 * defaults rather than assume non-null.
 *
 * <p>The compact constructor defensively copies {@code weeklyOffDays};
 * {@code null} stays {@code null} (meaning "not supplied"), distinct from an
 * explicitly empty list.
 */
public record TenantProfile(
        String tenantId,
        String name,
        String industry,
        String about,
        List<Integer> weeklyOffDays,
        String timezone,
        String leaveYearType,
        Integer leaveYearStartMonth,
        Boolean allowCrossYearLeave) {

    public TenantProfile {
        weeklyOffDays = weeklyOffDays == null ? null : List.copyOf(weeklyOffDays);
    }

    /** Display-only profile (pre-Wave-W shape); policy fields are null. */
    public TenantProfile(String tenantId, String name, String industry, String about) {
        this(tenantId, name, industry, about, null, null, null, null, null);
    }
}
