package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.platform.tenant.EmployeePayrollProfilePort;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Employees-owned adapter for {@link EmployeePayrollProfilePort}: exposes the
 * statutory flags ({@code pfExempt}, {@code epsEligible}) plus the identity
 * fields statutory exports need (UAN/PF/ESI numbers, employee code, full name,
 * state, work location, employment type, joining date) without payroll
 * importing the employees module. Tenant-scoped; soft-deleted rows are never
 * returned.
 * Every mapped field is nullable-safe: a blank employee column stays null
 * rather than failing.
 */
@Component
public class EmployeePayrollProfilePortAdapter implements EmployeePayrollProfilePort {

    private final EmployeeRepository employeeRepository;

    public EmployeePayrollProfilePortAdapter(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
    }

    @Override
    public Map<String, EmployeePayrollProfile> profilesById(String tenantId, Iterable<String> employeeIds) {
        Map<String, EmployeePayrollProfile> result = new LinkedHashMap<>();
        if (tenantId == null || tenantId.isBlank() || employeeIds == null) {
            return result;
        }
        for (Employee employee : employeeRepository.findByIdInAndTenantIdAndDeletedAtIsNull(employeeIds, tenantId)) {
            if (employee != null && employee.getId() != null) {
                result.put(employee.getId(), new EmployeePayrollProfile(
                        employee.getId(), employee.getPfExempt(), employee.getEpsEligible(),
                        employee.getUan(), employee.getPfNumber(), employee.getEsiNumber(),
                        employee.getEmployeeCode(), fullName(employee), employee.getState(),
                        employee.getWorkLocation(),
                        present(employee.getBankAccountNumber()), present(employee.getIfscCode()),
                        present(employee.getPan()), trimmedOrNull(employee.getEmploymentType()),
                        isoJoiningDate(employee.getJoiningDate())));
            }
        }
        return result;
    }

    /** Presence fact for validation checks (Wave BK): true when the employee column holds a value. */
    private static Boolean present(String value) {
        return value != null && !value.isBlank();
    }

    /**
     * Joining date for first-payslip TDS annualisation (Task 10, H2): strict
     * ISO {@code yyyy-MM-dd} string, or null when blank/absent/unparseable.
     * Strict parse only (fix round 1, M3): trailing garbage — including a
     * trailing time part — is rejected to null, never silently truncated to
     * its first 10 chars; the assembler then uses its fallback path.
     */
    private static String isoJoiningDate(String value) {
        String trimmed = trimmedOrNull(value);
        if (trimmed == null) {
            return null;
        }
        try {
            return LocalDate.parse(trimmed).toString();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** Employment type for pay-group matching (Wave S4): trimmed value, or null when blank/absent (unknown). */
    private static String trimmedOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    /** First + last name joined with a single space; null when both parts are blank. */
    private static String fullName(Employee employee) {
        String first = employee.getFirstName() == null ? "" : employee.getFirstName().trim();
        String last = employee.getLastName() == null ? "" : employee.getLastName().trim();
        String joined = (first + " " + last).trim();
        return joined.isEmpty() ? null : joined;
    }
}
