package com.workzenhr.modules.reports.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Implementation of {@link ReportQueryService} — port of the six TS builders
 * ({@code report-workforce}, {@code report-attendance-leave},
 * {@code report-payroll-recruitment}).
 *
 * <p>Reports own no data, and the module boundary forbids importing the owning
 * modules, so every read is a read-only {@link JdbcTemplate} projection of the
 * owner's table. Aggregation happens in memory, mirroring the TS builders
 * (which also scan a tenant's rows and fold them), so the chart semantics stay
 * comparable: headcount counts by {@code exit_date} rather than status,
 * attrition averages tenure at 30.44 days/month, the attendance report leaves
 * {@code HALF_DAY} out of its buckets, leave {@code byType} counts every status
 * while {@code byMonth} counts APPROVED only, and payroll reads APPROVED/PAID
 * runs only.
 *
 * <p>The payroll double gate and the {@code reports.exported} audit write live
 * in the controllers ({@code ReportsController} and {@code ReportLibraryController});
 * {@code exportReport} returns CSV text and the controller adds the
 * {@code text/csv} attachment framing. Rows are always tenant-scoped from the
 * server-side tenant context.
 */
@Service
@Transactional(readOnly = true)
public class ReportQueryServiceImpl implements ReportQueryService {

    private static final List<String> FUNNEL_STAGES =
            List.of("APPLIED", "SCREENING", "INTERVIEW", "OFFER", "HIRED", "REJECTED");

    private final JdbcTemplate jdbc;

    public ReportQueryServiceImpl(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // -- headcount ---------------------------------------------------------

    @Override
    public HeadcountReportDto getHeadcountReport(ReportQuery query) {
        String tenantId = ReportTenant.tenantId();
        List<EmployeeRow> employees = employees(tenantId, query);
        Map<String, String> departments = departments(tenantId);

        java.time.LocalDate today = com.workzenhr.platform.tenant.TenantDates.today(tenantId);
        YearMonth now = YearMonth.now(com.workzenhr.platform.tenant.TenantDates.zoneFor(tenantId, null));
        List<HeadcountChartPointDto> chart = new ArrayList<>();
        for (int i = 11; i >= 0; i--) {
            YearMonth month = now.minusMonths(i);
            LocalDate end = month.atEndOfMonth();
            long headcount = employees.stream().filter(e -> activeAt(e, end)).count();
            long joins = employees.stream()
                    .filter(e -> e.joining() != null && YearMonth.from(e.joining()).equals(month)).count();
            long exits = employees.stream()
                    .filter(e -> e.exit() != null && YearMonth.from(e.exit()).equals(month)).count();
            chart.add(new HeadcountChartPointDto(month.atDay(1).toString(), headcount, joins, exits));
        }

        Map<String, Long> byDept = new LinkedHashMap<>();
        departments.values().forEach(name -> byDept.put(name, 0L));
        for (EmployeeRow employee : employees) {
            if (employee.exit() != null && employee.exit().isBefore(today)) {
                continue;
            }
            String name = employee.departmentId() == null
                    ? "Unassigned"
                    : departments.getOrDefault(employee.departmentId(), "Unassigned");
            byDept.merge(name, 1L, Long::sum);
        }
        List<DepartmentCountDto> byDepartment = byDept.entrySet().stream()
                .map(entry -> new DepartmentCountDto(entry.getKey(), entry.getValue()))
                .toList();

        int year = today.getYear();
        long current = employees.stream().filter(e -> e.exit() == null).count();
        long joinsThisYear = employees.stream()
                .filter(e -> e.joining() != null && e.joining().getYear() == year).count();
        long exitsThisYear = employees.stream()
                .filter(e -> e.exit() != null && e.exit().getYear() == year).count();
        long exits12m = employees.stream()
                .filter(e -> e.exit() != null && e.exit().isAfter(today.minusMonths(12))).count();
        double attrition = current == 0 ? 0d : round1(exits12m * 100d / current);
        return new HeadcountReportDto(chart, byDepartment,
                new HeadcountSummaryDto(current, joinsThisYear, exitsThisYear, attrition));
    }

    // -- attrition ---------------------------------------------------------

    @Override
    public AttritionReportDto getAttritionReport(ReportQuery query) {
        String tenantId = ReportTenant.tenantId();
        List<EmployeeRow> employees = employees(tenantId, query);
        Map<String, String> departments = departments(tenantId);

        YearMonth now = YearMonth.now(com.workzenhr.platform.tenant.TenantDates.zoneFor(tenantId, null));
        List<AttritionChartPointDto> chart = new ArrayList<>();
        for (int i = 11; i >= 0; i--) {
            YearMonth month = now.minusMonths(i);
            long exits = employees.stream()
                    .filter(e -> e.exit() != null && YearMonth.from(e.exit()).equals(month)).count();
            chart.add(new AttritionChartPointDto(month.toString(), exits));
        }

        Map<String, Long> byDept = new LinkedHashMap<>();
        for (EmployeeRow employee : employees) {
            if (employee.exit() == null) {
                continue;
            }
            String name = employee.departmentId() == null
                    ? "Unassigned"
                    : departments.getOrDefault(employee.departmentId(), "Unassigned");
            byDept.merge(name, 1L, Long::sum);
        }
        List<AttritionByDepartmentDto> byDepartment = byDept.entrySet().stream()
                .map(entry -> new AttritionByDepartmentDto(entry.getKey(), entry.getValue()))
                .toList();

        LocalDate from = com.workzenhr.platform.tenant.TenantDates.today(tenantId).minusMonths(12);
        List<EmployeeRow> exited = employees.stream()
                .filter(e -> e.exit() != null && e.exit().isAfter(from)).toList();
        double avgTenure = exited.isEmpty() ? 0d : round1(exited.stream()
                .filter(e -> e.joining() != null)
                .mapToLong(e -> java.time.temporal.ChronoUnit.DAYS.between(e.joining(), e.exit()))
                .average().orElse(0d) / 30.44d);
        return new AttritionReportDto(chart, byDepartment,
                new AttritionSummaryDto(exited.size(), avgTenure));
    }

    // -- attendance --------------------------------------------------------

    @Override
    public AttendanceReportDto getAttendanceReport(ReportQuery query) {
        String tenantId = ReportTenant.tenantId();
        LocalDate[] window = window(query, tenantId);
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.add(window[0]);
        args.add(window[1]);
        String sql = """
                select a.date, a.status, a.employee_id, a.overtime_minutes, e.first_name, e.last_name
                  from attendance_record a
                  join employee e on e.id = a.employee_id and e.tenant_id = a.tenant_id
                 where a.tenant_id = ? and e.deleted_at is null
                   and a.date between ? and ?"""
                + populationClause("e", query, args)
                + " order by a.date";
        List<AttendanceRow> rows = jdbc.query(sql,
                (rs, i) -> new AttendanceRow(
                        rs.getObject(1, LocalDate.class), rs.getString(2), rs.getString(3),
                        rs.getInt(4), name(rs.getString(5), rs.getString(6))),
                args.toArray());

        Map<LocalDate, long[]> perDay = new LinkedHashMap<>();
        Map<String, long[]> perEmployee = new LinkedHashMap<>();
        Map<String, String> employeeNames = new LinkedHashMap<>();
        long present = 0;
        long late = 0;
        long absent = 0;
        long onLeave = 0;
        long overtime = 0;
        for (AttendanceRow row : rows) {
            long[] day = perDay.computeIfAbsent(row.date(), d -> new long[4]);
            long[] emp = perEmployee.computeIfAbsent(row.employeeId(), id -> new long[5]);
            employeeNames.put(row.employeeId(), row.name());
            switch (row.status() == null ? "" : row.status()) {
                case "PRESENT", "WFH" -> {
                    day[0]++;
                    emp[0]++;
                    present++;
                }
                case "LATE" -> {
                    day[1]++;
                    emp[1]++;
                    late++;
                }
                case "ABSENT" -> {
                    day[2]++;
                    emp[2]++;
                    absent++;
                }
                case "ON_LEAVE" -> {
                    day[3]++;
                    emp[3]++;
                    onLeave++;
                }
                default -> {
                    // HALF_DAY and unknown statuses are deliberately outside the buckets (TS parity).
                }
            }
            emp[4] += row.overtimeMinutes();
            overtime += row.overtimeMinutes();
        }

        List<AttendancePerDayDto> perDayRows = perDay.entrySet().stream()
                .map(entry -> new AttendancePerDayDto(entry.getKey().toString(), entry.getValue()[0],
                        entry.getValue()[1], entry.getValue()[2], entry.getValue()[3], 0))
                .toList();
        List<AttendanceChartPointDto> chart = perDayRows.stream()
                .map(day -> new AttendanceChartPointDto(day.date(), pct(day.present() + day.late(),
                        day.present() + day.late() + day.absent() + day.onLeave())))
                .toList();
        List<AttendanceByEmployeeDto> byEmployee = perEmployee.entrySet().stream()
                .map(entry -> new AttendanceByEmployeeDto(entry.getKey(),
                        employeeNames.getOrDefault(entry.getKey(), ""),
                        entry.getValue()[0], entry.getValue()[1], entry.getValue()[2],
                        entry.getValue()[3], entry.getValue()[4]))
                .toList();
        return new AttendanceReportDto(chart, byEmployee,
                new AttendanceSummaryDto(present, late, absent, onLeave, overtime));
    }

    // -- leave -------------------------------------------------------------

    @Override
    public LeaveReportDto getLeaveReport(ReportQuery query) {
        String tenantId = ReportTenant.tenantId();
        int year = query == null || query.year() == null
                ? com.workzenhr.platform.tenant.TenantDates.today(tenantId).getYear() : query.year();
        Map<String, String> types = new LinkedHashMap<>();
        jdbc.query("select id, name from leave_type where tenant_id = ? and deleted_at is null order by name",
                rs -> {
                    types.put(rs.getString(1), rs.getString(2));
                }, tenantId);

        List<Object> leaveArgs = new ArrayList<>();
        leaveArgs.add(tenantId);
        leaveArgs.add(year + "%");
        String population = populationClause("e", query, leaveArgs);
        List<LeaveRow> rows = jdbc.query("""
                select lr.leave_type_id, lr.days, lr.status, lr.start_date
                  from leave_request lr
                  left join employee e on e.id = lr.employee_id and e.tenant_id = lr.tenant_id
                 where lr.tenant_id = ? and lr.start_date like ?"""
                        + population,
                (rs, i) -> new LeaveRow(rs.getString(1), rs.getBigDecimal(2), rs.getString(3),
                        rs.getString(4)),
                leaveArgs.toArray());

        Map<String, long[]> byType = new LinkedHashMap<>();
        for (LeaveRow row : rows) {
            long[] bucket = byType.computeIfAbsent(row.leaveTypeId(), id -> new long[]{0, 0});
            bucket[0]++;
            bucket[1] += row.days() == null ? 0 : Math.round(row.days().doubleValue());
        }
        List<LeaveByTypeDto> byTypeRows = byType.entrySet().stream()
                .map(entry -> new LeaveByTypeDto(
                        types.getOrDefault(entry.getKey(), entry.getKey()),
                        entry.getValue()[0], entry.getValue()[1]))
                .toList();

        double[] byMonth = new double[12];
        for (LeaveRow row : rows) {
            if (!"APPROVED".equals(row.status()) || row.startDate() == null) {
                continue;
            }
            LocalDate date = parseDate(row.startDate());
            if (date != null && date.getYear() == year) {
                byMonth[date.getMonthValue() - 1] += row.days() == null ? 0 : row.days().doubleValue();
            }
        }
        List<LeaveByMonthDto> byMonthRows = new ArrayList<>();
        for (int month = 1; month <= 12; month++) {
            byMonthRows.add(new LeaveByMonthDto(month, round1(byMonth[month - 1])));
        }
        long pending = rows.stream().filter(row -> "PENDING".equals(row.status())).count();
        return new LeaveReportDto(byTypeRows, byMonthRows, pending);
    }

    // -- payroll -----------------------------------------------------------

    @Override
    public PayrollReportDto getPayrollReport(ReportQuery query) {
        String tenantId = ReportTenant.tenantId();
        int year = query == null || query.year() == null
                ? com.workzenhr.platform.tenant.TenantDates.today(tenantId).getYear() : query.year();
        List<RunRow> runs = jdbc.query("""
                select period_month, total_gross, total_deductions, total_net, employee_count
                  from payroll_runs
                 where tenant_id = ? and period_year = ? and status in ('APPROVED', 'PAID')
                 order by period_month""",
                (rs, i) -> new RunRow(rs.getInt(1), rs.getBigDecimal(2), rs.getBigDecimal(3),
                        rs.getBigDecimal(4), rs.getInt(5)),
                tenantId, year);

        List<PayrollByMonthDto> byMonth = runs.stream()
                .map(run -> new PayrollByMonthDto(run.month(), nonNull(run.gross()),
                        nonNull(run.deductions()), nonNull(run.net()), run.employees()))
                .toList();
        BigDecimal totalNet = runs.stream().map(run -> nonNull(run.net()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal avg = runs.isEmpty()
                ? BigDecimal.ZERO.setScale(2)
                : totalNet.divide(BigDecimal.valueOf(runs.size()), 2, RoundingMode.HALF_UP);
        return new PayrollReportDto(byMonth, new PayrollSummaryDto(totalNet, avg, runs.size()));
    }

    // -- recruitment -------------------------------------------------------

    @Override
    public RecruitmentReportDto getRecruitmentReport(ReportQuery query) {
        String tenantId = ReportTenant.tenantId();
        List<CandidateRow> candidates = jdbc.query("""
                select c.stage, c.source, c.applied_at, c.hired_at, j.title
                  from candidate c
                  left join job_opening j on j.id = c.job_opening_id and j.tenant_id = c.tenant_id
                 where c.tenant_id = ?""",
                (rs, i) -> new CandidateRow(rs.getString(1), rs.getString(2),
                        rs.getObject(3, LocalDateTime.class), rs.getObject(4, LocalDateTime.class),
                        rs.getString(5)),
                tenantId);

        Map<String, Long> counts = new LinkedHashMap<>();
        FUNNEL_STAGES.forEach(stage -> counts.put(stage, 0L));
        for (CandidateRow candidate : candidates) {
            counts.merge(candidate.stage() == null ? "APPLIED" : candidate.stage(), 1L, Long::sum);
        }
        List<RecruitmentFunnelDto> funnel = counts.entrySet().stream()
                .map(entry -> new RecruitmentFunnelDto(entry.getKey(), entry.getValue()))
                .toList();

        Map<String, long[]> hireDays = new LinkedHashMap<>();
        for (CandidateRow candidate : candidates) {
            if (!"HIRED".equals(candidate.stage()) || candidate.appliedAt() == null) {
                continue;
            }
            LocalDateTime hired = candidate.hiredAt() == null
                    ? candidate.appliedAt()
                    : candidate.hiredAt();
            long days = Math.max(1, java.time.Duration.between(candidate.appliedAt(), hired).toDays());
            hireDays.computeIfAbsent(candidate.jobTitle() == null ? "Unassigned" : candidate.jobTitle(),
                    key -> new long[]{days, 1});
        }
        List<RecruitmentTimeToHireDto> timeToHire = hireDays.entrySet().stream()
                .map(entry -> new RecruitmentTimeToHireDto(entry.getKey(),
                        Math.max(1, entry.getValue()[0] / entry.getValue()[1])))
                .toList();

        Map<String, Long> sources = new LinkedHashMap<>();
        for (CandidateRow candidate : candidates) {
            String source = candidate.source() == null || candidate.source().isBlank()
                    ? "unspecified"
                    : candidate.source();
            sources.merge(source, 1L, Long::sum);
        }
        List<RecruitmentSourceDto> sourceRows = sources.entrySet().stream()
                .map(entry -> new RecruitmentSourceDto(entry.getKey(), entry.getValue()))
                .toList();
        return new RecruitmentReportDto(funnel, timeToHire, sourceRows);
    }

    // -- csv ---------------------------------------------------------------

    @Override
    public String exportReport(ReportKey report, ReportQuery query) {
        StringBuilder csv = new StringBuilder();
        switch (report) {
            case HEADCOUNT -> {
                csv.append("month,headcount,joins,exits\n");
                getHeadcountReport(query).chart().forEach(point -> csv.append(point.month()).append(',')
                        .append(point.headcount()).append(',').append(point.joins()).append(',')
                        .append(point.exits()).append('\n'));
                csv.append("\nname,count\n");
                getHeadcountReport(query).byDepartment().forEach(row -> csv.append(escape(row.name()))
                        .append(',').append(row.count()).append('\n'));
            }
            case ATTRITION -> {
                csv.append("month,exits\n");
                getAttritionReport(query).chart().forEach(point -> csv.append(point.month()).append(',')
                        .append(point.exits()).append('\n'));
            }
            case ATTENDANCE -> {
                csv.append("employeeId,name,present,late,absent,onLeave,overtimeMinutes\n");
                getAttendanceReport(query).byEmployee().forEach(row -> csv.append(row.employeeId()).append(',')
                        .append(escape(row.name())).append(',').append(row.present()).append(',')
                        .append(row.late()).append(',').append(row.absent()).append(',')
                        .append(row.onLeave()).append(',').append(row.overtimeMinutes()).append('\n'));
            }
            case LEAVE -> {
                csv.append("type,requests,days\n");
                getLeaveReport(query).byType().forEach(row -> csv.append(escape(row.name())).append(',')
                        .append(row.requests()).append(',').append(row.days()).append('\n'));
            }
            case PAYROLL -> {
                csv.append("month,gross,deductions,net,employees\n");
                getPayrollReport(query).byMonth().forEach(row -> csv.append(row.month()).append(',')
                        .append(row.gross()).append(',').append(row.deductions()).append(',')
                        .append(row.net()).append(',').append(row.employees()).append('\n'));
            }
            case RECRUITMENT -> {
                csv.append("stage,count\n");
                getRecruitmentReport(query).funnel().forEach(row -> csv.append(escape(row.stage()))
                        .append(',').append(row.count()).append('\n'));
            }
            default -> throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Unknown report.");
        }
        return csv.toString();
    }

    // -- helpers -----------------------------------------------------------

    private List<EmployeeRow> employees(String tenantId, ReportQuery query) {
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        String sql = """
                select e.department_id, e.joining_date, e.exit_date from employee e
                 where e.tenant_id = ? and e.deleted_at is null"""
                + populationClause("e", query, args);
        return jdbc.query(sql,
                (rs, i) -> new EmployeeRow(rs.getString(1), parseDate(rs.getString(2)),
                        parseDate(rs.getString(3))),
                args.toArray());
    }

    /**
     * Shared population filters (issue #114): department, office location and
     * employment type, appended as parameterized predicates on the employee
     * join. Reports whose catalog entry does not declare {@code population}
     * simply never pass a query with these set.
     */
    private static String populationClause(String alias, ReportQuery query, List<Object> args) {
        if (query == null) {
            return "";
        }
        StringBuilder sql = new StringBuilder();
        if (query.departmentId() != null && !query.departmentId().isBlank()) {
            sql.append(" and ").append(alias).append(".department_id = ?");
            args.add(query.departmentId().trim());
        }
        if (query.locationId() != null && !query.locationId().isBlank()) {
            sql.append(" and ").append(alias).append(".location_id = ?");
            args.add(query.locationId().trim());
        }
        if (query.employmentType() != null && !query.employmentType().isBlank()) {
            sql.append(" and ").append(alias).append(".employment_type = ?");
            args.add(query.employmentType().trim());
        }
        return sql.toString();
    }

    private Map<String, String> departments(String tenantId) {
        Map<String, String> departments = new LinkedHashMap<>();
        jdbc.query("select id, name from department where tenant_id = ? and deleted_at is null order by name",
                rs -> {
                    departments.put(rs.getString(1), rs.getString(2));
                }, tenantId);
        return departments;
    }

    private static boolean activeAt(EmployeeRow employee, LocalDate end) {
        boolean joined = employee.joining() == null || !employee.joining().isAfter(end);
        boolean notExited = employee.exit() == null || employee.exit().isAfter(end);
        return joined && notExited;
    }

    private LocalDate[] window(ReportQuery query, String tenantId) {
        LocalDate from = query == null ? null : parseDate(query.from());
        LocalDate to = query == null ? null : parseDate(query.to());
        LocalDate today = com.workzenhr.platform.tenant.TenantDates.today(tenantId);
        if (from == null) {
            from = today.withDayOfMonth(1);
        }
        if (to == null) {
            to = today.withDayOfMonth(today.lengthOfMonth());
        }
        return new LocalDate[]{from, to};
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

    private static String name(String first, String last) {
        String value = ((first == null ? "" : first) + " " + (last == null ? "" : last)).trim();
        return value.isEmpty() ? "" : value;
    }

    private static BigDecimal nonNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO.setScale(2) : value;
    }

    private static double pct(long part, long total) {
        return total == 0 ? 0d : round1(part * 100d / total);
    }

    private static double round1(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.contains(",") || value.contains("\"")
                ? "\"" + value.replace("\"", "\"\"") + "\""
                : value;
    }

    private record EmployeeRow(String departmentId, LocalDate joining, LocalDate exit) {
    }

    private record AttendanceRow(LocalDate date, String status, String employeeId, int overtimeMinutes,
                                 String name) {
    }

    private record LeaveRow(String leaveTypeId, BigDecimal days, String status, String startDate) {
    }

    private record RunRow(int month, BigDecimal gross, BigDecimal deductions, BigDecimal net, int employees) {
    }

    private record CandidateRow(String stage, String source, LocalDateTime appliedAt,
                               LocalDateTime hiredAt, String jobTitle) {
    }
}
