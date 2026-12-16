package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class TenantBusinessDateTest {

    private static final Clock UTC = Clock.fixed(Instant.parse("2026-06-15T19:00:00Z"), ZoneId.of("UTC"));

    @AfterEach
    void clear() {
        TenantContextHolder.clear();
    }

    @Test
    void businessTodayFollowsTheTenantZone() {
        // 19:00Z is still 15 Jun in UTC but already 16 Jun in IST.
        assertThat(AttendanceShiftCalculator.businessToday("t1", UTC)).isEqualTo(LocalDate.of(2026, 6, 15));

        TenantContextHolder.set(new TenantContext(
                "t1", "acme", "acme.example.com", ZoneId.of("Asia/Kolkata"), "ACTIVE"));
        assertThat(AttendanceShiftCalculator.businessToday("t1", UTC)).isEqualTo(LocalDate.of(2026, 6, 16));
        assertThat(AttendanceShiftCalculator.businessNow("t1", UTC))
                .isEqualTo(LocalDateTime.of(2026, 6, 16, 0, 30));
    }

    @Test
    void aContextForAnotherTenantIsIgnored() {
        TenantContextHolder.set(new TenantContext(
                "other", "other", "other.example.com", ZoneId.of("Asia/Kolkata"), "ACTIVE"));
        assertThat(AttendanceShiftCalculator.businessZone("t1", UTC)).isEqualTo(ZoneId.of("UTC"));
    }

    @Test
    void unboundRequestsFallBackToTheClockZone() {
        assertThat(AttendanceShiftCalculator.businessZone("t1", UTC)).isEqualTo(ZoneId.of("UTC"));
    }

}
