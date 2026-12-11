package com.workzenhr.modules.reports.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Task 15 (audit §9): {@code trend} and {@code perDay} ran the identical
 * 14-day attendance query twice. The overview now computes the per-day
 * buckets once and folds them into the trend shape (present =
 * PRESENT + LATE + HALF_DAY) via {@link OverviewServiceImpl#trendFrom}.
 */
class OverviewServiceImplTest {

    @Test
    void trendFromFoldsLateAndHalfDayIntoPresent() {
        List<AttendanceTrendDto> trend = OverviewServiceImpl.trendFrom(List.of(
                new AttendancePerDayDto("2026-12-10", 10, 2, 3, 1, 4),
                new AttendancePerDayDto("2026-12-11", 20, 0, 5, 0, 0)));

        assertThat(trend).containsExactly(
                new AttendanceTrendDto("2026-12-10", 16, 3, 1),
                new AttendanceTrendDto("2026-12-11", 20, 5, 0));
    }

    @Test
    void trendFromPreservesZeroFilledDaysAndExactCounts() {
        // perDay zero-fills days with no attendance rows; the fold must
        // pass those rows through unchanged rather than dropping them.
        List<AttendanceTrendDto> trend = OverviewServiceImpl.trendFrom(List.of(
                new AttendancePerDayDto("2026-12-09", 0, 0, 0, 0, 0),
                new AttendancePerDayDto("2026-12-10", 1, 1, 1, 1, 1),
                new AttendancePerDayDto("2026-12-11", 0, 0, 0, 0, 0)));

        assertThat(trend).hasSize(3);
        assertThat(trend.get(0)).isEqualTo(new AttendanceTrendDto("2026-12-09", 0, 0, 0));
        assertThat(trend.get(1)).isEqualTo(new AttendanceTrendDto("2026-12-10", 3, 1, 1));
        assertThat(trend.get(2)).isEqualTo(new AttendanceTrendDto("2026-12-11", 0, 0, 0));
    }

    @Test
    void trendFromEmptyInputIsEmpty() {
        assertThat(OverviewServiceImpl.trendFrom(List.of())).isEmpty();
    }
}
