package com.workzenhr.modules.reports.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.platform.tenant.TenantApiEntitlementPort;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;

/**
 * Task 15 (audit §9): {@code trend} and {@code perDay} ran the identical
 * 14-day attendance query twice. The overview now computes the per-day
 * buckets once and folds them into the trend shape (present =
 * PRESENT + LATE + HALF_DAY) via {@link OverviewServiceImpl#trendFrom}.
 *
 * <p>SEC-02 section gates: cross-module sections require their feature-gated
 * catalog module entitlement and fail closed when denied or unavailable.
 */
class OverviewServiceImplTest {

    private static final String TENANT = "tenant-9";

    private RecordingJdbcTemplate jdbc;
    private CurrentUserProvider currentUserProvider;
    private TenantApiEntitlementPort entitlementPort;
    private OverviewServiceImpl service;

    @BeforeEach
    void setUp() {
        jdbc = new RecordingJdbcTemplate();
        currentUserProvider = mock(CurrentUserProvider.class);
        entitlementPort = mock(TenantApiEntitlementPort.class);
        service = new OverviewServiceImpl(jdbc, currentUserProvider, entitlementPort);
        when(entitlementPort.denialForModule(anyString(), anyString()))
                .thenReturn(Optional.empty());
        SessionContextHolder.set(user(List.of("*")), "sess-1");
        TenantContextHolder.set(new TenantContext(
                TENANT, "acme", "acme.example.com", ZoneId.of("UTC"), "ACTIVE"));
        when(currentUserProvider.currentTenantUser()).thenReturn(Optional.of(user(List.of("*"))));
    }

    @AfterEach
    void tearDown() {
        SessionContextHolder.clear();
        TenantContextHolder.clear();
    }

    private static CurrentUser user(List<String> permissions) {
        return new CurrentUser("u1", TENANT, "hr@acme.test", "HR", "OWNER", "ACTIVE", "emp-1",
                false, permissions, SessionScope.TENANT);
    }

    private void denyModule(String moduleKey) {
        when(entitlementPort.denialForModule(TENANT, moduleKey))
                .thenReturn(Optional.of(new TenantApiEntitlementPort.Denial(
                        "FEATURE_NOT_ENTITLED", "Module not entitled.")));
    }

    private boolean queried(String fragment) {
        return jdbc.queries.stream().anyMatch(sql -> sql.contains(fragment));
    }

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

    @Test
    void entitledModulesQueryAllCrossModuleSections() {
        OverviewDto overview = service.getOverview();

        assertThat(overview.perDay()).hasSize(14);
        assertThat(overview.attendanceTrend()).hasSize(14);
        assertThat(queried("from attendance_record")).isTrue();
        assertThat(queried("from leave_request lr")).isTrue();
        assertThat(queried("from holiday")).isTrue();
        assertThat(queried("from job_opening")).isTrue();
        assertThat(queried("from candidate")).isTrue();
        assertThat(queried("from interview")).isTrue();
    }

    @Test
    void attendanceDenialHidesOnlyAttendanceSections() {
        denyModule("attendance");

        OverviewDto overview = service.getOverview();

        assertThat(overview.attendanceTrend()).isEmpty();
        assertThat(overview.perDay()).isEmpty();
        assertThat(overview.upcomingHolidays()).isEmpty();
        assertThat(overview.kpis().presentToday()).isZero();
        assertThat(overview.kpis().absentToday()).isZero();
        assertThat(overview.kpis().onLeaveToday()).isZero();
        assertThat(queried("from attendance_record")).isFalse();
        assertThat(queried("from holiday")).isFalse();
        assertThat(queried("from leave_request lr")).isTrue();
        assertThat(queried("from job_opening")).isTrue();
        assertThat(queried("from candidate")).isTrue();
        assertThat(queried("from interview")).isTrue();
    }

    @Test
    void leaveDenialHidesOnlyLeaveSections() {
        denyModule("leave");

        OverviewDto overview = service.getOverview();

        assertThat(overview.pendingLeaveRequests()).isEmpty();
        assertThat(overview.whosOut()).isEmpty();
        assertThat(overview.whosOutTotal()).isZero();
        assertThat(queried("from leave_request")).isFalse();
        assertThat(queried("from attendance_record")).isTrue();
        assertThat(queried("from job_opening")).isTrue();
    }

    @Test
    void recruitmentDenialHidesOnlyRecruitmentSections() {
        denyModule("recruitment");

        OverviewDto overview = service.getOverview();

        assertThat(overview.recruitmentSnapshot())
                .isEqualTo(new RecruitmentSnapshotDto(0, 0, 0));
        assertThat(overview.kpis().openPositions()).isZero();
        assertThat(queried("from job_opening")).isFalse();
        assertThat(queried("from candidate")).isFalse();
        assertThat(queried("from interview")).isFalse();
        assertThat(queried("from attendance_record")).isTrue();
        assertThat(queried("from leave_request lr")).isTrue();
    }

    @Test
    void entitlementFailureFailsClosedForAffectedSectionsOnly() {
        when(entitlementPort.denialForModule(TENANT, "attendance"))
                .thenThrow(new IllegalStateException("settings store unavailable"));

        OverviewDto overview = service.getOverview();

        assertThat(overview.attendanceTrend()).isEmpty();
        assertThat(overview.perDay()).isEmpty();
        assertThat(overview.upcomingHolidays()).isEmpty();
        assertThat(queried("from attendance_record")).isFalse();
        assertThat(queried("from holiday")).isFalse();
        assertThat(queried("from leave_request lr")).isTrue();
        assertThat(queried("from job_opening")).isTrue();
    }

    @Test
    void permissionStillGatesPendingLeaveWhenLeaveModuleIsEntitled() {
        when(currentUserProvider.currentTenantUser())
                .thenReturn(Optional.of(user(List.of("employees:read"))));

        OverviewDto overview = service.getOverview();

        assertThat(overview.pendingLeaveRequests()).isEmpty();
        assertThat(overview.recentActivities()).isEmpty();
        assertThat(jdbc.queries.stream().anyMatch(sql ->
                sql.contains("from leave_request") && sql.contains("lr.status = 'PENDING'")))
                .isFalse();
        assertThat(jdbc.queries.stream().anyMatch(sql ->
                sql.contains("from leave_request") && sql.contains("lr.status = 'APPROVED'")))
                .isTrue();
    }

    @Test
    void legacyConstructorWithoutEntitlementPortFailsClosedForCrossModuleSections() {
        OverviewServiceImpl legacy = new OverviewServiceImpl(jdbc);

        OverviewDto overview = legacy.getOverview();

        assertThat(overview.attendanceTrend()).isEmpty();
        assertThat(overview.perDay()).isEmpty();
        assertThat(overview.pendingLeaveRequests()).isEmpty();
        assertThat(overview.whosOut()).isEmpty();
        assertThat(overview.recruitmentSnapshot())
                .isEqualTo(new RecruitmentSnapshotDto(0, 0, 0));
        assertThat(queried("from attendance_record")).isFalse();
        assertThat(queried("from leave_request")).isFalse();
        assertThat(queried("from job_opening")).isFalse();
        assertThat(queried("from employee")).isTrue();
        assertThat(queried("from approval_step")).isTrue();
    }

    private static final class RecordingJdbcTemplate extends JdbcTemplate {

        private final List<String> queries = new ArrayList<>();

        @Override
        public <T> List<T> query(String sql, RowMapper<T> rowMapper, Object... args) {
            queries.add(sql);
            return List.of();
        }

        @Override
        public void query(String sql, RowCallbackHandler rch, Object... args) {
            queries.add(sql);
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            queries.add(sql);
            return requiredType.cast(0L);
        }
    }
}
