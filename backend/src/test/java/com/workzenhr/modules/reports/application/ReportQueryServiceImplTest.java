package com.workzenhr.modules.reports.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.SessionContextHolder;
import com.workzenhr.modules.auth.domain.SessionScope;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;

/**
 * Shared population filters (issue #114) on the fixed reports: department,
 * location and employment type are appended as bound predicates to the
 * employee-derived queries, and reports that do not support them stay
 * unchanged (the tenant predicate remains first).
 */
class ReportQueryServiceImplTest {

    private static final String TENANT = "tenant-9";

    private RecordingJdbcTemplate jdbc;
    private ReportQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        jdbc = new RecordingJdbcTemplate();
        service = new ReportQueryServiceImpl(jdbc);
        SessionContextHolder.set(user(), "sess-1");
        TenantContextHolder.set(new TenantContext(
                TENANT, "acme", "acme.example.com", ZoneId.of("UTC"), "ACTIVE"));
    }

    @AfterEach
    void tearDown() {
        SessionContextHolder.clear();
        TenantContextHolder.clear();
    }

    private static CurrentUser user() {
        return new CurrentUser("u1", TENANT, "hr@acme.test", "HR", "OWNER", "ACTIVE", "emp-1",
                false, List.of("*"), SessionScope.TENANT);
    }

    private static ReportQuery population() {
        return new ReportQuery(null, "2026-01-01", "2026-01-31", 2026,
                "dept-1", "loc-1", "FULL_TIME");
    }

    @Test
    void headcountAppliesPopulationFilters() {
        service.getHeadcountReport(population());

        Captured employees = jdbc.first("from employee e");
        assertThat(employees.sql())
                .contains("e.department_id = ?")
                .contains("e.location_id = ?")
                .contains("e.employment_type = ?");
        assertThat(employees.args()).containsExactly(TENANT, "dept-1", "loc-1", "FULL_TIME");
    }

    @Test
    void withoutFiltersThePredicateIsAbsent() {
        service.getHeadcountReport(new ReportQuery(null, null, null, null));

        Captured employees = jdbc.first("from employee e");
        assertThat(employees.sql()).doesNotContain("e.department_id = ?");
        assertThat(employees.args()).containsExactly(TENANT);
    }

    @Test
    void attendanceAppliesFiltersAfterTheDateWindow() {
        service.getAttendanceReport(population());

        Captured attendance = jdbc.first("from attendance_record a");
        assertThat(attendance.sql())
                .contains("a.date between ? and ?")
                .contains("e.department_id = ?");
        assertThat(attendance.args())
                .containsExactly(TENANT, java.time.LocalDate.parse("2026-01-01"),
                        java.time.LocalDate.parse("2026-01-31"), "dept-1", "loc-1", "FULL_TIME");
    }

    @Test
    void leaveAppliesFiltersAfterTheYearPattern() {
        service.getLeaveReport(population());

        Captured leave = jdbc.first("from leave_request lr");
        assertThat(leave.sql()).contains("lr.start_date like ?").contains("e.location_id = ?");
        assertThat(leave.args()).containsExactly(TENANT, "2026%", "dept-1", "loc-1", "FULL_TIME");
    }

    @Test
    void payrollAndRecruitmentKeepTheirOwnScopes() {
        service.getPayrollReport(population());
        service.getRecruitmentReport(population());

        assertThat(jdbc.first("from payroll_runs").sql()).doesNotContain("department_id = ?");
        assertThat(jdbc.first("from candidate c").sql()).doesNotContain("department_id = ?");
    }

    private record Captured(String sql, List<Object> args) {
    }

    private static final class RecordingJdbcTemplate extends JdbcTemplate {

        private final List<Captured> calls = new ArrayList<>();

        Captured first(String fragment) {
            return calls.stream()
                    .filter(call -> call.sql().contains(fragment))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("No query containing: " + fragment));
        }

        @Override
        public <T> List<T> query(String sql, RowMapper<T> rowMapper, Object... args) {
            calls.add(new Captured(sql, args == null ? List.of() : List.of(args)));
            return List.of();
        }

        @Override
        public void query(String sql, RowCallbackHandler rch, Object... args) {
            calls.add(new Captured(sql, args == null ? List.of() : List.of(args)));
        }
    }
}
