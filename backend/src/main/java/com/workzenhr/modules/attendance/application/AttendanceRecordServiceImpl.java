package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.AttendanceStatus;
import com.workzenhr.modules.attendance.infrastructure.AttendanceRecordRepository;
import com.workzenhr.common.BusinessException;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Attendance records read operations — port of TS
 * {@code attendance-record.service.server.ts} (list / me / summary).
 *
 * <p>Mirrored TS rules: self-scoping for callers without
 * {@code attendance:read_all} (their employeeId filter is ignored, never
 * honoured cross-user); reversed from/to rejected; list defaults page 1 /
 * pageSize 15; {@code /me} month window is leap-safe and its summary counts
 * PRESENT/LATE/ABSENT/ON_LEAVE/HALF_DAY/HOLIDAY rows and sums worked/overtime
 * minutes; {@code /summary} defaults to the 14 days ending at {@code to}
 * (today when absent — TS {@code resolveSummaryWindow}), caps the range at
 * 92 days, zero-fills every calendar day in {@code perDay}, groups
 * {@code perEmployee} with overtime sums, and sorts per-employee rows by name.
 *
 * <p>Employee name/code enrichment comes from the foundation
 * {@code EmployeeProfilePort} (batched; null when no port/unknown employee) and
 * per-employee summary rows sort by display name. "Today" for default windows
 * uses {@link AttendanceShiftCalculator#businessToday} (bound tenant timezone,
 * else the injected Clock's zone).
 */
@Service
@Transactional(readOnly = true)
public class AttendanceRecordServiceImpl implements AttendanceRecordService {

    private static final String READ_ALL_PERMISSION = "attendance:read_all";
    private static final int MAX_SUMMARY_RANGE_DAYS = 92;
    private static final Pattern MONTH_PATTERN = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");

    private final AttendanceRecordRepository attendanceRecordRepository;
    private final Clock clock;
    /** Optional employees-module profile facts: enriches employeeName on rows. */
    private com.workzenhr.platform.tenant.EmployeeProfilePort employeeProfilePort;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setEmployeeProfilePort(com.workzenhr.platform.tenant.EmployeeProfilePort employeeProfilePort) {
        this.employeeProfilePort = employeeProfilePort;
    }

    private com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile profile(String tenantId, String employeeId) {
        if (employeeProfilePort == null || tenantId == null || tenantId.isBlank()
                || employeeId == null || employeeId.isBlank()) {
            return null;
        }
        try {
            return employeeProfilePort.profileById(tenantId, employeeId).orElse(null);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> profilesById(
            String tenantId, java.util.List<String> employeeIds) {
        if (employeeProfilePort == null || tenantId == null || tenantId.isBlank()
                || employeeIds == null || employeeIds.isEmpty()) {
            return java.util.Map.of();
        }
        try {
            java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> found =
                    employeeProfilePort.profilesById(tenantId, employeeIds);
            return found == null ? java.util.Map.of() : found;
        } catch (RuntimeException ignored) {
            return java.util.Map.of();
        }
    }

    private static String profileName(com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile profile) {
        return profile == null || profile.displayName() == null || profile.displayName().isBlank()
                ? null : profile.displayName();
    }

    @Autowired
    public AttendanceRecordServiceImpl(AttendanceRecordRepository attendanceRecordRepository, Clock clock) {
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.clock = clock;
    }

    @Override
    public AttendanceRecordListResponse listAttendanceRecords(
            AttendanceRecordActorContext context, AttendanceRecordListQuery query) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());

        if (query.from() != null && query.to() != null && query.from().isAfter(query.to())) {
            throw new BusinessException("'from' must not be after 'to'.");
        }
        int page = query.page() != null ? query.page() : 1;
        int pageSize = query.pageSize() != null ? query.pageSize() : 15;
        if (page < 1) {
            throw new BusinessException("page must be at least 1.");
        }
        if (pageSize < 1 || pageSize > 100) {
            throw new BusinessException("pageSize must be between 1 and 100.");
        }

        boolean readAll = hasReadAll(context.permissions());
        // Self-scope: without read_all the caller only ever sees own records.
        String employeeFilter = readAll ? query.employeeId() : employeeOrNoMatch(context.employeeId());

        Specification<AttendanceRecord> specification = (root, criteriaQuery, criteriaBuilder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(criteriaBuilder.equal(root.get("tenantId"), tenantId));
            if (employeeFilter != null) {
                predicates.add(criteriaBuilder.equal(root.get("employeeId"), employeeFilter));
            }
            // Date window: single day wins over from..to (TS order); bounds inclusive.
            if (query.date() != null) {
                predicates.add(criteriaBuilder.equal(root.get("date"), query.date()));
            } else {
                if (query.from() != null) {
                    predicates.add(criteriaBuilder.greaterThanOrEqualTo(root.get("date"), query.from()));
                }
                if (query.to() != null) {
                    predicates.add(criteriaBuilder.lessThanOrEqualTo(root.get("date"), query.to()));
                }
            }
            if (query.status() != null) {
                predicates.add(criteriaBuilder.equal(root.get("status"), query.status()));
            }
            return criteriaBuilder.and(predicates.toArray(new Predicate[0]));
        };

        Page<AttendanceRecord> result = attendanceRecordRepository.findAll(
                specification, PageRequest.of(page - 1, pageSize, Sort.by(Sort.Direction.DESC, "date")));
        java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> profiles =
                profilesById(tenantId, result.getContent().stream()
                        .map(AttendanceRecord::getEmployeeId)
                        .filter(java.util.Objects::nonNull)
                        .distinct()
                        .toList());
        List<AttendanceRecordDTO> rows = result.getContent().stream()
                .map(record -> {
                    com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile profile =
                            record.getEmployeeId() == null ? null : profiles.get(record.getEmployeeId());
                    return AttendanceShiftCalculator.toRecordDTO(record, profileName(profile),
                            profile == null ? null : profile.employeeCode());
                })
                .toList();
        return new AttendanceRecordListResponse(rows, result.getTotalElements(), page, pageSize);
    }

    @Override
    public MyAttendanceResponse getMyAttendance(AttendanceRecordActorContext context, AttendanceMeQuery query) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());
        String employeeId = AttendanceShiftCalculator.requireEmployeeId(context.employeeId());

        LocalDate today = AttendanceShiftCalculator.businessToday(tenantId, clock);
        String month = query.month() != null ? query.month() : YearMonth.from(today).toString();
        YearMonth yearMonth = parseMonth(month);
        LocalDate monthStart = yearMonth.atDay(1);
        LocalDate monthEnd = yearMonth.atEndOfMonth();

        List<AttendanceRecord> records =
                attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDateBetweenOrderByDateAsc(
                        tenantId, employeeId, monthStart, monthEnd);

        Counts counts = new Counts();
        int totalMinutes = 0;
        int overtimeMinutes = 0;
        for (AttendanceRecord record : records) {
            counts.add(record.getStatus());
            totalMinutes += record.getWorkedMinutes() != null ? record.getWorkedMinutes() : 0;
            overtimeMinutes += record.getOvertimeMinutes() != null ? record.getOvertimeMinutes() : 0;
        }
        MyAttendanceSummary summary = new MyAttendanceSummary(
                counts.present,
                counts.late,
                counts.absent,
                counts.onLeave,
                counts.halfDay,
                counts.holiday,
                totalMinutes,
                overtimeMinutes);
        com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile own = profile(tenantId, employeeId);
        String ownName = profileName(own);
        String ownCode = own == null ? null : own.employeeCode();
        List<AttendanceRecordDTO> rows = records.stream()
                .map(record -> AttendanceShiftCalculator.toRecordDTO(record, ownName, ownCode))
                .toList();
        return new MyAttendanceResponse(yearMonth.toString(), rows, summary);
    }

    @Override
    public AttendanceSummaryResponse getAttendanceSummary(
            AttendanceRecordActorContext context, AttendanceSummaryQuery query) {
        String tenantId = AttendanceShiftCalculator.requireTenantId(context.tenantId());

        // TS resolveSummaryWindow: explicit bounds win; otherwise the 14 days
        // ending at `to` (tenant today when `to` is absent).
        LocalDate to = query.to() != null ? query.to() : AttendanceShiftCalculator.businessToday(tenantId, clock);
        LocalDate from = query.from() != null ? query.from() : to.minusDays(13);
        if (from.isAfter(to)) {
            throw new BusinessException("'from' must not be after 'to'.");
        }
        long spanDays = ChronoUnit.DAYS.between(from, to) + 1;
        if (spanDays > MAX_SUMMARY_RANGE_DAYS) {
            throw new BusinessException(
                    "The date range is limited to " + MAX_SUMMARY_RANGE_DAYS + " days.");
        }

        List<AttendanceRecord> records =
                attendanceRecordRepository.findByTenantIdAndDateBetweenOrderByDateAsc(tenantId, from, to);
        // SEC-02: the summary aggregates every employee's statuses and names.
        // Without attendance:read_all (or the "*" wildcard) it is self-scoped,
        // exactly like the register list above - never tenant-wide.
        if (!hasReadAll(context.permissions())) {
            String ownEmployeeId = context.employeeId();
            records = records == null ? List.of() : records.stream()
                    .filter(record -> record != null
                            && ownEmployeeId != null
                            && ownEmployeeId.equals(record.getEmployeeId()))
                    .toList();
        }

        Map<LocalDate, Counts> perDay = new LinkedHashMap<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            perDay.put(date, new Counts());
        }
        Map<String, EmployeeCounts> perEmployee = new LinkedHashMap<>();
        Counts totals = new Counts();

        for (AttendanceRecord record : records) {
            Counts day = perDay.get(record.getDate());
            if (day != null) {
                day.add(record.getStatus());
            }
            totals.add(record.getStatus());
            EmployeeCounts employee =
                    perEmployee.computeIfAbsent(record.getEmployeeId(), id -> new EmployeeCounts(id));
            employee.counts.add(record.getStatus());
            employee.overtimeMinutes += record.getOvertimeMinutes() != null ? record.getOvertimeMinutes() : 0;
        }

        List<AttendanceDaySummary> perDayRows = new ArrayList<>();
        perDay.forEach((date, counts) -> perDayRows.add(new AttendanceDaySummary(
                date, counts.present, counts.late, counts.absent, counts.onLeave, counts.halfDay, counts.holiday)));

        // TS sorts by employee name; names come from the employees-module
        // profile lookup (one batched query), id is the fallback sort key.
        java.util.Map<String, com.workzenhr.platform.tenant.EmployeeProfilePort.EmployeeProfile> summaryProfiles =
                profilesById(tenantId, new java.util.ArrayList<>(perEmployee.keySet()));
        List<AttendanceEmployeeSummary> perEmployeeRows = perEmployee.values().stream()
                .sorted(Comparator.comparing((EmployeeCounts employee) -> {
                    String name = profileName(summaryProfiles.get(employee.employeeId));
                    return name == null ? "" : name.toLowerCase(java.util.Locale.ROOT);
                }).thenComparing(employee -> employee.employeeId))
                .map(employee -> new AttendanceEmployeeSummary(
                        employee.employeeId,
                        profileName(summaryProfiles.get(employee.employeeId)),
                        employee.counts.present,
                        employee.counts.late,
                        employee.counts.absent,
                        employee.counts.onLeave,
                        employee.counts.halfDay,
                        employee.counts.holiday,
                        employee.overtimeMinutes))
                .toList();

        AttendanceTotals totalsRow = new AttendanceTotals(
                totals.present, totals.late, totals.absent, totals.onLeave, totals.halfDay, totals.holiday);
        return new AttendanceSummaryResponse(from, to, perDayRows, perEmployeeRows, totalsRow);
    }

    /** TS self-scope sentinel: a caller with no employee profile sees nothing ("none"). */
    private static String employeeOrNoMatch(String employeeId) {
        return employeeId != null ? employeeId : "none";
    }

    /**
     * Workspace-wide attendance reads need {@code attendance:read_all}; the
     * OWNER/SUPER_ADMIN session's {@code "*"} wildcard implies every
     * permission (same rule as {@code CurrentUserProviderImpl}).
     */
    private static boolean hasReadAll(List<String> permissions) {
        return permissions != null
                && (permissions.contains("*") || permissions.contains(READ_ALL_PERMISSION));
    }

    private static YearMonth parseMonth(String month) {
        if (!MONTH_PATTERN.matcher(month).matches()) {
            throw new BusinessException("month must be YYYY-MM.");
        }
        try {
            return YearMonth.parse(month);
        } catch (DateTimeParseException ex) {
            throw new BusinessException("month must be YYYY-MM.");
        }
    }

    /** Status buckets; an unknown/null status simply adds nothing (TS bucket null). */
    private static final class Counts {
        int present;
        int late;
        int absent;
        int onLeave;
        int halfDay;
        int holiday;

        void add(AttendanceStatus status) {
            if (status == null) {
                return;
            }
            switch (status) {
                case PRESENT -> present++;
                case LATE -> late++;
                case ABSENT -> absent++;
                case ON_LEAVE -> onLeave++;
                case HALF_DAY -> halfDay++;
                case HOLIDAY -> holiday++;
                // Approved WFH is a present-day marker, never an absence.
                case WFH -> present++;
            }
        }
    }

    private static final class EmployeeCounts {
        final String employeeId;
        final Counts counts = new Counts();
        int overtimeMinutes;

        EmployeeCounts(String employeeId) {
            this.employeeId = employeeId;
        }
    }
}
