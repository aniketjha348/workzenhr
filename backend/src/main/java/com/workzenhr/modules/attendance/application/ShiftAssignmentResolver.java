package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.domain.ShiftAssignment;
import com.workzenhr.modules.attendance.domain.ShiftAssignmentSourceType;
import com.workzenhr.modules.attendance.infrastructure.ShiftAssignmentRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftRepository;
import com.workzenhr.common.BusinessException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Effective-dated shift resolution (V13, Zoho P7 eligibility depth):
 *
 * <ol>
 *   <li>EMPLOYEE assignment effective on the date (latest effective_from,
 *       then latest created_at)</li>
 *   <li>DEPARTMENT, then TEAM, then LOCATION, then DESIGNATION assignments
 *       (same in-tier ordering)</li>
 *   <li>the legacy single {@code Employee.shiftId} when the caller supplies
 *       it (existing assignments keep working untouched)</li>
 *   <li>the tenant default shift, then the static TS fallback shift</li>
 * </ol>
 *
 * <p>Assignment rows pointing at a soft-deleted/missing shift are skipped
 * tier-by-tier (a deleted shift must never resolve). The punch path supplies
 * only the employee dimension (org facts live in the employees module behind
 * a port that does not expose them yet), so there the group tiers and the
 * legacy tier are honestly skipped and EMPLOYEE rows &gt; default &gt; fallback
 * applies; swap approvals write EMPLOYEE rows, so they take effect on punch
 * immediately.
 */
@Service
@Transactional(readOnly = true)
public class ShiftAssignmentResolver {

    public static final String SOURCE_EMPLOYEE_ASSIGNMENT = "EMPLOYEE_ASSIGNMENT";
    public static final String SOURCE_DEPARTMENT_ASSIGNMENT = "DEPARTMENT_ASSIGNMENT";
    public static final String SOURCE_TEAM_ASSIGNMENT = "TEAM_ASSIGNMENT";
    public static final String SOURCE_LOCATION_ASSIGNMENT = "LOCATION_ASSIGNMENT";
    public static final String SOURCE_DESIGNATION_ASSIGNMENT = "DESIGNATION_ASSIGNMENT";
    public static final String SOURCE_LEGACY_SHIFT_ID = "LEGACY_SHIFT_ID";
    public static final String SOURCE_DEFAULT_SHIFT = "DEFAULT_SHIFT";
    public static final String SOURCE_FALLBACK_SHIFT = "FALLBACK_SHIFT";

    /** Within a tier: latest effective_from wins, then latest created_at. */
    private static final Comparator<ShiftAssignment> EFFECTIVE_ORDER =
            Comparator.<ShiftAssignment, java.time.LocalDate>comparing(
                            ShiftAssignment::getEffectiveFrom,
                            Comparator.nullsLast(Comparator.<java.time.LocalDate>naturalOrder()))
                    .thenComparing(
                            ShiftAssignment::getCreatedAt,
                            Comparator.nullsLast(Comparator.<java.time.LocalDateTime>naturalOrder()))
                    .reversed();

    private final ShiftAssignmentRepository assignmentRepository;
    private final ShiftRepository shiftRepository;

    @Autowired
    public ShiftAssignmentResolver(ShiftAssignmentRepository assignmentRepository, ShiftRepository shiftRepository) {
        this.assignmentRepository = assignmentRepository;
        this.shiftRepository = shiftRepository;
    }

    /** Resolved shift plus where it came from ({@code assignmentId} null outside assignment tiers). */
    public record Resolution(Shift shift, String source, String assignmentId) {
    }

    public Resolution resolve(String tenantId, EmployeeAssignmentContext employee, LocalDate date) {
        AttendanceShiftCalculator.requireTenantId(tenantId);
        if (employee == null || date == null) {
            throw new BusinessException("Employee assignment context and date are required.");
        }
        Resolution byEmployee = resolveTier(tenantId, ShiftAssignmentSourceType.EMPLOYEE,
                singleNonBlank(employee.employeeId()), date, SOURCE_EMPLOYEE_ASSIGNMENT);
        if (byEmployee != null) {
            return byEmployee;
        }
        Resolution byDepartment = resolveTier(tenantId, ShiftAssignmentSourceType.DEPARTMENT,
                singleNonBlank(employee.departmentId()), date, SOURCE_DEPARTMENT_ASSIGNMENT);
        if (byDepartment != null) {
            return byDepartment;
        }
        Resolution byTeam = resolveTier(tenantId, ShiftAssignmentSourceType.TEAM,
                nonBlank(employee.teamIds()), date, SOURCE_TEAM_ASSIGNMENT);
        if (byTeam != null) {
            return byTeam;
        }
        Resolution byLocation = resolveTier(tenantId, ShiftAssignmentSourceType.LOCATION,
                singleNonBlank(employee.locationId()), date, SOURCE_LOCATION_ASSIGNMENT);
        if (byLocation != null) {
            return byLocation;
        }
        Resolution byDesignation = resolveTier(tenantId, ShiftAssignmentSourceType.DESIGNATION,
                singleNonBlank(employee.designationId()), date, SOURCE_DESIGNATION_ASSIGNMENT);
        if (byDesignation != null) {
            return byDesignation;
        }
        if (isNotBlank(employee.legacyShiftId())) {
            Shift legacy = liveShift(tenantId, employee.legacyShiftId());
            if (legacy != null) {
                return new Resolution(legacy, SOURCE_LEGACY_SHIFT_ID, null);
            }
        }
        Shift fallback = AttendanceShiftCalculator.resolveShift(shiftRepository, tenantId);
        String source = Boolean.TRUE.equals(fallback.getIsDefault())
                ? SOURCE_DEFAULT_SHIFT
                : SOURCE_FALLBACK_SHIFT;
        return new Resolution(fallback, source, null);
    }

    /** Convenience for callers that only need the shift (punch / auto-checkout paths). */
    public Shift resolveShift(String tenantId, EmployeeAssignmentContext employee, LocalDate date) {
        return resolve(tenantId, employee, date).shift();
    }

    private Resolution resolveTier(String tenantId, ShiftAssignmentSourceType sourceType,
                                   List<String> sourceIds, LocalDate date, String label) {
        if (sourceIds.isEmpty()) {
            return null;
        }
        List<ShiftAssignment> rows = assignmentRepository
                .findByTenantIdAndSourceTypeAndSourceIdInOrderByEffectiveFromDescCreatedAtDesc(
                        tenantId, sourceType, sourceIds);
        if (rows == null || rows.isEmpty()) {
            return null;
        }
        List<ShiftAssignment> effective = new ArrayList<>();
        for (ShiftAssignment row : rows) {
            if (row.isEffectiveOn(date)) {
                effective.add(row);
            }
        }
        effective.sort(EFFECTIVE_ORDER);
        for (ShiftAssignment row : effective) {
            Shift shift = liveShift(tenantId, row.getShiftId());
            if (shift != null) {
                return new Resolution(shift, label, row.getId());
            }
        }
        return null;
    }

    private Shift liveShift(String tenantId, String shiftId) {
        if (!isNotBlank(shiftId)) {
            return null;
        }
        return shiftRepository.findByIdAndTenantIdAndDeletedAtIsNull(shiftId, tenantId).orElse(null);
    }

    private static List<String> singleNonBlank(String value) {
        return isNotBlank(value) ? List.of(value.trim()) : List.of();
    }

    private static List<String> nonBlank(List<String> values) {
        List<String> result = new ArrayList<>();
        if (values != null) {
            for (String value : values) {
                if (isNotBlank(value)) {
                    result.add(value.trim());
                }
            }
        }
        return result;
    }

    private static boolean isNotBlank(String value) {
        return value != null && !value.isBlank();
    }
}
