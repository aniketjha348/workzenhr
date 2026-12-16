package com.workzenhr.platform.tenant;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Tenant timezone business-date resolution + fallbacks. */
class TenantDatesTest {

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    private static TenantContext bound(String tenantId, String zone) {
        return new TenantContext(tenantId, "acme", "acme.example.com", ZoneId.of(zone), "ACTIVE");
    }

    @Test
    void usesBoundTenantTimezoneWhenTenantMatches() {
        // 2026-12-16T20:00Z is already 2026-12-17 in Asia/Kolkata (+05:30).
        Clock clock = Clock.fixed(Instant.parse("2026-12-16T20:00:00Z"), ZoneOffset.UTC);
        TenantContextHolder.set(bound("t1", "Asia/Kolkata"));

        assertEquals(LocalDate.of(2026, 12, 17), TenantDates.today("t1", clock));
        assertEquals(ZoneId.of("Asia/Kolkata"), TenantDates.zoneFor("t1", clock));
    }

    @Test
    void ignoresBoundTenantOfADifferentWorkspace() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-16T20:00:00Z"), ZoneOffset.UTC);
        TenantContextHolder.set(bound("other", "Asia/Kolkata"));

        assertEquals(LocalDate.of(2026, 12, 16), TenantDates.today("t1", clock));
        assertEquals(ZoneOffset.UTC, TenantDates.zoneFor("t1", clock));
    }

    @Test
    void fallsBackToClockZoneWithoutBoundContext() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-16T20:00:00Z"), ZoneId.of("Asia/Kolkata"));

        assertEquals(LocalDate.of(2026, 12, 17), TenantDates.today("t1", clock));
        assertEquals(LocalDate.of(2026, 12, 16),
                TenantDates.today("t1", Clock.fixed(Instant.parse("2026-12-16T20:00:00Z"), ZoneOffset.UTC)));
    }

    @Test
    void blankTenantAcceptsAnyBoundContext() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-16T20:00:00Z"), ZoneOffset.UTC);
        TenantContextHolder.set(bound("t1", "Asia/Kolkata"));

        assertEquals(LocalDate.of(2026, 12, 17), TenantDates.today(null, clock));
    }
}
