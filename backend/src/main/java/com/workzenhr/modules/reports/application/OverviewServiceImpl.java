package com.workzenhr.modules.reports.application;

import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.platform.tenant.TenantApiEntitlementPort;
import com.workzenhr.platform.tenant.TenantDates;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.MonthDay;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Implementation of {@link OverviewService} — port of the TS inline
 * {@code /overview} route logic.
 *
 * <p>Mirrored: the KPI counts exclude EXITED employees, "present today" folds
 * PRESENT + LATE + HALF_DAY, a missing or soft-deleted department is reported
 * as {@code Unassigned}, the 14-day attendance trend and today's buckets come
 * from {@code attendance_record}, pending leave is capped at 6, who's-out at
 * 10 (with the full total), upcoming holidays at 3, recent activities at 8,
 * and the recruitment snapshot counts OPEN jobs, non-terminal candidates and
 * interviews in the current week.
 *
 * <p>Gates (Wave X + SEC-02): {@code pendingLeaveRequests} needs
 * {@code leave:read_all} and {@code recentActivities} needs {@code audit:read}
 * — both resolved from the authenticated session (fail-closed to "no
 * permission" when no session is bound, e.g. legacy service-level callers).
 * Cross-module sections additionally require the owning feature-gated module
 * entitlement via {@link TenantApiEntitlementPort#denialForModule(String, String)}:
 * attendance KPIs/trend/per-day/holidays require {@code attendance}, pending
 * leave and who's-out require {@code leave}, and the recruitment snapshot /
 * open positions KPI require {@code recruitment}. A denial, unavailable
 * entitlement check, or null port fails only the affected sections closed.
 * "Today" follows the tenant timezone from the server-resolved tenant context
 * via {@link TenantDates} (falling back to the server zone only when no
 * holder context is bound). The route-level {@code employees:read} gate lives
 * in the controller.
 *
 * <p>Still deferred (honest): leave-type colour keys (the tenant leave type
 * table carries no colour column in V1, so the DTO field stays null rather
 * than being invented).
 */
@Service
@Transactional(readOnly = true)
public class OverviewServiceImpl implements OverviewService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private final JdbcTemplate jdbc;
    private final CurrentUserProvider currentUserProvider; // may be null via legacy ctor
    private final TenantApiEntitlementPort tenantApiEntitlementPort; // may be null via legacy ctor

    public OverviewServiceImpl(JdbcTemplate jdbc) {
        this(jdbc, null, null);
    }

    public OverviewServiceImpl(JdbcTemplate jdbc, CurrentUserProvider currentUserProvider) {
        this(jdbc, currentUserProvider, null);
    }

    @Autowired
    public OverviewServiceImpl(JdbcTemplate jdbc,
                               CurrentUserProvider currentUserProvider,
                               TenantApiEntitlementPort tenantApiEntitlementPort) {
        this.jdbc = jdbc;
        this.currentUserProvider = currentUserProvider;
        this.tenantApiEntitlementPort = tenantApiEntitlementPort;
    }

    @Override
    public OverviewDto getOverview() {
        String tenantId = ReportTenant.tenantId();
        LocalDate today = TenantDates.today(tenantId);
        List<String> permissions = currentPermissions();
        boolean canReadAttendance = isModuleEntitled(tenantId, "attendance");
        boolean canReadLeave = isModuleEntitled(tenantId, "leave");
        boolean canReadRecruitment = isModuleEntitled(tenantId, "recruitment");
        boolean canReadPendingLeave = canReadLeave && hasPermission(permissions, "leave:read_all");
        boolean canReadActivities = hasPermission(permissions, "audit:read");
        Map<String, String> departments = departments(tenantId);
        List<EmployeeRow> employees = employees(tenantId);

        OverviewKpisDto kpis = new OverviewKpisDto(
                employees.stream().filter(e -> !"EXITED".equals(e.status())).count(),
                canReadAttendance
                        ? attendanceCount(tenantId, today, List.of("PRESENT", "LATE", "HALF_DAY")) : 0,
                canReadAttendance
                        ? attendanceCount(tenantId, today, List.of("ABSENT")) : 0,
                canReadAttendance
                        ? attendanceCount(tenantId, today, List.of("ON_LEAVE")) : 0,
                count(tenantId, "select count(*) from approval_step where tenant_id = ? and status = 'PENDING'"),
                canReadRecruitment
                        ? count(tenantId, "select count(*) from job_opening where tenant_id = ? and status = 'OPEN'")
                        : 0);

        // Task 15 (audit §9): trend and perDay ran the identical 14-day
        // attendance query twice; compute perDay once and fold the trend
        // out of it (present = PRESENT + LATE + HALF_DAY).
        List<AttendancePerDayDto> perDay = canReadAttendance ? perDay(tenantId, today) : List.of();
        List<AttendanceTrendDto> trend = trendFrom(perDay);

        RecruitmentSnapshotDto recruitmentSnapshot = canReadRecruitment
                ? recruitmentSnapshot(tenantId, today)
                : new RecruitmentSnapshotDto(0, 0, 0);
        List<OverviewWhosOutDto> whosOut = canReadLeave ? whosOut(tenantId, today) : List.of();
        long whosOutTotal = canReadLeave ? whosOutTotal(tenantId, today) : 0;

        return new OverviewDto(
                kpis,
                trend,
                perDay,
                distribution(employees, departments),
                birthdays(employees, today),
                anniversaries(employees, today),
                pendingLeave(tenantId, canReadPendingLeave),
                activities(tenantId, canReadActivities),
                recruitmentSnapshot,
                whosOut,
                whosOutTotal,
                canReadAttendance ? upcomingHolidays(tenantId, today) : List.of());
    }

    /**
     * Folds per-day buckets into the trend shape: present counts
     * PRESENT + LATE + HALF_DAY (the former {@code trend()} query's bucketing),
     * absent/onLeave pass through. Zero-filled days in {@code perDay} stay
     * zero-filled here.
     */
    static List<AttendanceTrendDto> trendFrom(List<AttendancePerDayDto> perDay) {
        if (perDay == null || perDay.isEmpty()) {
            return List.of();
        }
        return perDay.stream()
                .map(day -> new AttendanceTrendDto(day.date(),
                        day.present() + day.late() + day.halfDay(), day.absent(), day.onLeave()))
                .toList();
    }

    private List<AttendancePerDayDto> perDay(String tenantId, LocalDate today) {
        LocalDate from = today.minusDays(13);
        Map<LocalDate, long[]> buckets = new LinkedHashMap<>();
        jdbc.query("select date, status from attendance_record where tenant_id = ? and date between ? and ?",
                rs -> {
                    LocalDate date = rs.getObject(1, LocalDate.class);
                    long[] bucket = buckets.computeIfAbsent(date, d -> new long[5]);
                    switch (rs.getString(2) == null ? "" : rs.getString(2)) {
                        case "PRESENT" -> bucket[0]++;
                        case "WFH" -> bucket[0]++;
                        case "LATE" -> bucket[1]++;
                        case "ABSENT" -> bucket[2]++;
                        case "ON_LEAVE" -> bucket[3]++;
                        case "HALF_DAY" -> bucket[4]++;
                        default -> {
                        }
                    }
                }, tenantId, from, today);
        List<AttendancePerDayDto> rows = new ArrayList<>();
        for (int i = 13; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            long[] bucket = buckets.getOrDefault(date, new long[5]);
            rows.add(new AttendancePerDayDto(date.format(DATE), bucket[0], bucket[1], bucket[2],
                    bucket[3], bucket[4]));
        }
        return rows;
    }

    private List<DepartmentCountDto> distribution(List<EmployeeRow> employees, Map<String, String> departments) {
        Map<String, Long> counts = new LinkedHashMap<>();
        employees.stream().filter(e -> !"EXITED".equals(e.status())).forEach(employee -> {
            String name = employee.departmentId() == null
                    ? "Unassigned"
                    : departments.getOrDefault(employee.departmentId(), "Unassigned");
            counts.merge(name, 1L, Long::sum);
        });
        return counts.entrySet().stream()
                .map(entry -> new DepartmentCountDto(entry.getKey(), entry.getValue()))
                .toList();
    }

    private List<UpcomingBirthdayDto> birthdays(List<EmployeeRow> employees, LocalDate today) {
        List<UpcomingBirthdayDto> rows = new ArrayList<>();
        for (EmployeeRow employee : employees) {
            LocalDate dob = parseDate(employee.dateOfBirth());
            MonthDay day = dayWithin(dob, today, 30);
            if (day == null || dob == null) {
                continue;
            }
            LocalDate next = day.atYear(today.getYear());
            if (next.isBefore(today)) {
                next = day.atYear(today.getYear() + 1);
            }
            rows.add(new UpcomingBirthdayDto(employee.id(), employee.name(), next.format(DATE),
                    next.getYear() - dob.getYear()));
        }
        return rows.stream().limit(10).toList();
    }

    private List<UpcomingAnniversaryDto> anniversaries(List<EmployeeRow> employees, LocalDate today) {
        List<UpcomingAnniversaryDto> rows = new ArrayList<>();
        for (EmployeeRow employee : employees) {
            LocalDate joining = parseDate(employee.joiningDate());
            MonthDay day = dayWithin(joining, today, 30);
            if (day == null || joining == null || "EXITED".equals(employee.status())) {
                continue;
            }
            LocalDate next = day.atYear(today.getYear());
            if (next.isBefore(today)) {
                next = day.atYear(today.getYear() + 1);
            }
            int years = next.getYear() - joining.getYear();
            if (years > 0) {
                rows.add(new UpcomingAnniversaryDto(employee.id(), employee.name(), next.format(DATE), years));
            }
        }
        return rows.stream().limit(10).toList();
    }

    private List<OverviewPendingLeaveDto> pendingLeave(String tenantId, boolean allowed) {
        if (!allowed) {
            return List.of();
        }
        return jdbc.query("""
                select lr.id, lr.employee_id, e.first_name, e.last_name, e.employee_code,
                       lr.leave_type_id, lt.name, lr.start_date, lr.end_date, lr.days, lr.reason,
                       lr.status, lr.reviewer_email, lr.review_note, lr.reviewed_at, lr.created_at
                  from leave_request lr
                  join employee e on e.id = lr.employee_id and e.tenant_id = lr.tenant_id
                  left join leave_type lt on lt.id = lr.leave_type_id and lt.tenant_id = lr.tenant_id
                 where lr.tenant_id = ? and lr.status = 'PENDING'
                 order by lr.created_at desc
                 limit 6""",
                (rs, i) -> new OverviewPendingLeaveDto(
                        rs.getString(1), rs.getString(2),
                        (nullToEmpty(rs.getString(3)) + " " + nullToEmpty(rs.getString(4))).trim(),
                        rs.getString(5), rs.getString(6), rs.getString(7), null,
                        rs.getString(8), rs.getString(9),
                        rs.getBigDecimal(10) == null ? 0d : rs.getBigDecimal(10).doubleValue(),
                        rs.getString(11), rs.getString(12), rs.getString(13), rs.getString(14),
                        rs.getString(15), rs.getString(16)),
                tenantId);
    }

    private List<OverviewActivityDto> activities(String tenantId, boolean allowed) {
        if (!allowed) {
            return List.of();
        }
        return jdbc.query("""
                select id, actor_email, actor_role, action, entity_type, entity_id, summary, created_at
                  from tenant_audit_log where tenant_id = ?
                 order by created_at desc limit 8""",
                (rs, i) -> new OverviewActivityDto(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7),
                        rs.getString(8)),
                tenantId);
    }

    private RecruitmentSnapshotDto recruitmentSnapshot(String tenantId, LocalDate today) {
        LocalDate monday = today.minusDays(today.getDayOfWeek().getValue() - 1L);
        long interviews = count(tenantId, """
                select count(*) from interview where tenant_id = ?
                  and scheduled_at >= ? and scheduled_at < ?""",
                monday.atStartOfDay(), monday.plusDays(7).atStartOfDay());
        long active = count(tenantId, """
                select count(*) from candidate where tenant_id = ?
                  and coalesce(stage, '') not in ('HIRED', 'REJECTED')""");
        return new RecruitmentSnapshotDto(
                count(tenantId, "select count(*) from job_opening where tenant_id = ? and status = 'OPEN'"),
                active, interviews);
    }

    private List<OverviewWhosOutDto> whosOut(String tenantId, LocalDate today) {
        return jdbc.query("""
                select lr.employee_id, e.first_name, e.last_name, e.employee_code, lt.name, lr.end_date
                  from leave_request lr
                  join employee e on e.id = lr.employee_id and e.tenant_id = lr.tenant_id
                  left join leave_type lt on lt.id = lr.leave_type_id and lt.tenant_id = lr.tenant_id
                 where lr.tenant_id = ? and lr.status = 'APPROVED'
                   and lr.start_date <= ? and lr.end_date >= ?
                 order by lr.end_date
                 limit 10""",
                (rs, i) -> new OverviewWhosOutDto(rs.getString(1),
                        (nullToEmpty(rs.getString(2)) + " " + nullToEmpty(rs.getString(3))).trim(),
                        rs.getString(4), rs.getString(5), null, rs.getString(6)),
                tenantId, today.format(DATE), today.format(DATE));
    }

    private long whosOutTotal(String tenantId, LocalDate today) {
        return count(tenantId, """
                select count(*) from leave_request where tenant_id = ? and status = 'APPROVED'
                  and start_date <= ? and end_date >= ?""",
                today.format(DATE), today.format(DATE));
    }

    private List<OverviewHolidayDto> upcomingHolidays(String tenantId, LocalDate today) {
        return jdbc.query("""
                select id, name, date, type from holiday
                 where tenant_id = ? and deleted_at is null and date >= ?
                 order by date limit 3""",
                (rs, i) -> new OverviewHolidayDto(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getString(4)),
                tenantId, today);
    }

    private long attendanceCount(String tenantId, LocalDate date, List<String> statuses) {
        String placeholders = String.join(",", statuses.stream().map(status -> "?").toList());
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(date);
        args.addAll(statuses);
        Long value = jdbc.queryForObject(
                "select count(*) from attendance_record where tenant_id = ? and date = ? and status in ("
                        + placeholders + ")", Long.class, args.toArray());
        return value == null ? 0 : value;
    }

    private long count(String tenantId, String sql, Object... extra) {
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.addAll(List.of(extra));
        Long value = jdbc.queryForObject(sql, Long.class, args.toArray());
        return value == null ? 0 : value;
    }

    private Map<String, String> departments(String tenantId) {
        Map<String, String> departments = new LinkedHashMap<>();
        jdbc.query("select id, name from department where tenant_id = ? and deleted_at is null",
                rs -> {
                    departments.put(rs.getString(1), rs.getString(2));
                }, tenantId);
        return departments;
    }

    private List<EmployeeRow> employees(String tenantId) {
        return jdbc.query("""
                select id, first_name, last_name, employment_status, department_id, date_of_birth, joining_date
                  from employee where tenant_id = ? and deleted_at is null""",
                (rs, i) -> new EmployeeRow(rs.getString(1),
                        (nullToEmpty(rs.getString(2)) + " " + nullToEmpty(rs.getString(3))).trim(),
                        rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7)),
                tenantId);
    }

    private static MonthDay dayWithin(LocalDate date, LocalDate today, int days) {
        if (date == null) {
            return null;
        }
        MonthDay day = MonthDay.from(date);
        for (int offset = 0; offset <= days; offset++) {
            if (MonthDay.from(today.plusDays(offset)).equals(day)) {
                return day;
            }
        }
        return null;
    }

    private static LocalDate parseDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim().substring(0, Math.min(10, value.trim().length())));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private boolean isModuleEntitled(String tenantId, String moduleKey) {
        if (tenantApiEntitlementPort == null) {
            return false;
        }
        try {
            return tenantApiEntitlementPort.denialForModule(tenantId, moduleKey).isEmpty();
        } catch (RuntimeException ex) {
            // Never expose a cross-module section when its entitlement cannot
            // be verified.
            return false;
        }
    }

    private List<String> currentPermissions() {
        if (currentUserProvider == null) {
            return List.of();
        }
        try {
            return currentUserProvider.currentTenantUser()
                    .map(CurrentUser::permissions)
                    .filter(java.util.Objects::nonNull)
                    .map(List::copyOf)
                    .orElseGet(List::of);
        } catch (RuntimeException ex) {
            return List.of();
        }
    }

    private static boolean hasPermission(List<String> permissions, String permission) {
        // TS hasPerm: a "*" grant satisfies every permission.
        return permissions != null
                && (permissions.contains("*") || permissions.contains(permission));
    }

    private record EmployeeRow(String id, String name, String status, String departmentId,
                               String dateOfBirth, String joiningDate) {
    }
}
