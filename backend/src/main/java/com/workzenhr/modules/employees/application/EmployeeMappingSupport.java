package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.EmployeeEvent;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Shared employees-owned helpers for the service impls (DTO salary gate,
 * tenant guard, date/code rules ported from TS {@code employee-rules.ts} /
 * {@code hr-logic.ts}). Package-private: not part of the wire contract.
 */
final public class EmployeeMappingSupport {

    static final Set<String> EMPLOYMENT_STATUSES = Set.of("PROBATION", "ACTIVE", "NOTICE_PERIOD", "EXITED");
    static final Set<String> EMPLOYMENT_TYPES = Set.of("FULL_TIME", "PART_TIME", "CONTRACT", "INTERN");
    static final Set<String> GENDERS = Set.of("MALE", "FEMALE", "OTHER");

    private static final Pattern EMAIL_RE = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern DATE_RE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern CODE_RE = Pattern.compile("^EMP-(\\d+)$");

    private EmployeeMappingSupport() {
    }

    /** Tenant identity comes ONLY from the actor context, never from a DTO. */
    static String tenantId(EmployeeActorContext ctx) {
        if (ctx == null || ctx.tenantId() == null || ctx.tenantId().isBlank()) {
            throw new BusinessException("Tenant context is required.");
        }
        return ctx.tenantId().trim();
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    static String normalizeEmail(String email) {
        String value = blankToNull(email);
        return value == null ? null : value.toLowerCase(Locale.ROOT);
    }

    static boolean isValidEmail(String email) {
        return email != null && EMAIL_RE.matcher(email).matches();
    }

    /** True only for real calendar dates in YYYY-MM-DD form (TS isRealDateString). */
    static boolean isRealDate(String value) {
        if (value == null || !DATE_RE.matcher(value).matches()) {
            return false;
        }
        try {
            String[] parts = value.split("-");
            LocalDate.of(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
            return true;
        } catch (DateTimeException | NumberFormatException e) {
            return false;
        }
    }

    static void requireRealDateIfPresent(String value, String fieldLabel) {
        if (value != null && !isRealDate(value)) {
            throw new BusinessException(fieldLabel + " must be a real calendar date (YYYY-MM-DD).");
        }
    }

    /** TS nextEmployeeCode: max EMP-<n> + 1, zero-padded to 4 (longer numbers keep their length). */
    public static String nextEmployeeCode(Collection<String> existingCodes) {
        long max = 0;
        if (existingCodes != null) {
            for (String code : existingCodes) {
                if (code == null) {
                    continue;
                }
                var m = CODE_RE.matcher(code.trim());
                if (m.matches()) {
                    max = Math.max(max, Long.parseLong(m.group(1)));
                }
            }
        }
        return "EMP-" + String.format("%04d", max + 1);
    }

    static String fullName(Employee e) {
        return e == null ? "" : fullName(e.getFirstName(), e.getLastName());
    }

    static String fullName(String firstName, String lastName) {
        String first = firstName == null ? "" : firstName.trim();
        String last = lastName == null ? "" : lastName.trim();
        return (first + " " + last).trim();
    }

    static String last4(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= 4 ? trimmed : trimmed.substring(trimmed.length() - 4);
    }

    static EmployeeEvent newEvent(String tenantId, String employeeId, String type, String detail, String actorEmail) {
        EmployeeEvent event = new EmployeeEvent();
        event.setTenantId(tenantId);
        event.setEmployeeId(employeeId);
        event.setType(type);
        event.setDetail(detail);
        event.setActorEmail(actorEmail);
        event.setCreatedAt(Instant.now());
        return event;
    }

    static boolean hasSalaryPermission(EmployeeActorContext ctx) {
        return ctx != null && ctx.hasPermission("employees:read_salary");
    }

    /**
     * Mirror of TS {@code toEmployeeDTO}: salary/bank/PAN/emergency/statutory
     * fields are exposed only under {@code employees:read_salary};
     * {@code ifscCode} is non-sensitive and always passes through.
     * {@code hasLogin} is null when the caller cannot know it (auth-owned;
     * TS omits the field on detail/patch/status payloads).
     */
    static EmployeeDTO toDTO(Employee e, boolean withSalary, String departmentName,
                             String designationTitle, String managerName, Boolean hasLogin) {
        return new EmployeeDTO(
                e.getId(),
                e.getEmployeeCode(),
                e.getFirstName(),
                e.getLastName(),
                fullName(e),
                e.getEmail(),
                e.getPhone(),
                e.getDateOfBirth(),
                e.getGender(),
                e.getDepartmentId(),
                departmentName,
                e.getDesignationId(),
                designationTitle,
                e.getManagerId(),
                managerName,
                e.getEmploymentType(),
                e.getEmploymentStatus(),
                e.getJoiningDate(),
                e.getExitDate(),
                e.getProbationMonths(),
                e.getConfirmedAt() == null ? null : e.getConfirmedAt().toString(),
                e.getWorkLocation(),
                e.getAddress(),
                e.getCity(),
                e.getState(),
                e.getPincode(),
                withSalary ? e.getSalaryMonthly() : null,
                withSalary ? e.getBankName() : null,
                withSalary ? e.getBankAccountNumber() : null,
                e.getIfscCode(),
                withSalary ? e.getBankAccountLast4() : null,
                withSalary ? e.getPanLast4() : null,
                withSalary ? e.getPan() : null,
                withSalary ? e.getEmergencyContactName() : null,
                withSalary ? e.getEmergencyContactPhone() : null,
                withSalary ? e.getUan() : null,
                withSalary ? e.getEsiNumber() : null,
                withSalary ? e.getPfNumber() : null,
                withSalary ? e.getEpsEligible() : null,
                withSalary ? e.getPfExempt() : null,
                hasLogin,
                e.getCreatedAt() == null ? null : e.getCreatedAt().toString(),
                e.getLocationId(),
                e.getPreviousEmploymentId());
    }
}
