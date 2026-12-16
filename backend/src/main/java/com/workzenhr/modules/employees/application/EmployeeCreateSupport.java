package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Employee;

import java.time.Instant;
import java.util.Locale;

/**
 * Pure create-path inputs for {@link EmployeeServiceImpl}: the top-section
 * validations that need no database (required fields, real dates, gender /
 * type / status whitelists, probation range, email format, salary/bank
 * permission gates), the effective start-status derivation, and the
 * request-to-entity mapping. All DB lookups (department/designation/
 * manager/location existence, duplicate email/login, employee-code
 * sequencing), the seat assertion and every save stay in the facade, in
 * their original order. Not a Spring bean: no proxy, no transaction
 * boundary of its own.
 */
final class EmployeeCreateSupport {

    private EmployeeCreateSupport() {
    }

    /** Validated create inputs the facade needs for its DB checks and the entity build. */
    record Validated(String email, String employmentType) {
    }

    /**
     * Pure validations from the top of the shared create path, in the
     * original order and with the original messages. The login block that
     * followed them (password/role/rank plus the duplicate-login lookup)
     * stays in the facade.
     */
    static Validated validateBasics(EmployeeActorContext ctx, EmployeeCreateRequest request) {
        requireNonBlank(request.firstName(), "First name is required.");
        requireNonBlank(request.lastName(), "Last name is required.");
        requireNonBlank(request.joiningDate(), "Joining date is required.");
        EmployeeMappingSupport.requireRealDateIfPresent(request.joiningDate(), "Joining date");
        EmployeeMappingSupport.requireRealDateIfPresent(request.dateOfBirth(), "Date of birth");
        if (request.gender() != null && !EmployeeMappingSupport.GENDERS.contains(request.gender())) {
            throw new BusinessException("Invalid gender.");
        }
        String employmentType = request.employmentType() == null ? "FULL_TIME" : request.employmentType();
        requireEmploymentType(employmentType);
        if (request.employmentStatus() != null) {
            requireStatus(request.employmentStatus());
        }
        if (request.probationMonths() != null && (request.probationMonths() < 1 || request.probationMonths() > 24)) {
            throw new BusinessException("Probation months must be between 1 and 24.");
        }
        String email = EmployeeMappingSupport.normalizeEmail(request.email());
        if (email != null && !EmployeeMappingSupport.isValidEmail(email)) {
            throw new BusinessException("Invalid email address.");
        }
        // Salary segregation (TS audit H5): setting salary/bank account needs the salary permission.
        if (request.salaryMonthly() != null && !ctx.hasPermission("employees:read_salary")) {
            throw new BusinessException("Setting a salary requires the salary permission.");
        }
        if (request.bankAccountNumber() != null && !ctx.hasPermission("employees:read_salary")) {
            throw new BusinessException("Setting a bank account number requires the salary permission.");
        }
        return new Validated(email, employmentType);
    }

    /** TS employee-rules.effectiveCreateStatus: explicit EXITED wins, then probation forces PROBATION. */
    static String effectiveStartStatus(EmployeeCreateRequest request) {
        if ("EXITED".equals(request.employmentStatus())) {
            return "EXITED";
        } else if (request.probationMonths() != null && request.probationMonths() != 0) {
            return "PROBATION";
        } else {
            return request.employmentStatus() == null ? "ACTIVE" : request.employmentStatus();
        }
    }

    /** Request-to-entity mapping for a create (not yet saved; the facade saves it after the seat check). */
    static Employee newEmployee(String tenantId, String employeeCode, String email, String employmentType,
                                String startStatus, String previousEmploymentId, EmployeeCreateRequest request) {
        Employee employee = new Employee();
        employee.setTenantId(tenantId);
        employee.setEmployeeCode(employeeCode);
        employee.setFirstName(request.firstName().trim());
        employee.setLastName(request.lastName().trim());
        employee.setEmail(email);
        employee.setPhone(EmployeeMappingSupport.blankToNull(request.phone()));
        employee.setDateOfBirth(request.dateOfBirth());
        employee.setGender(request.gender());
        employee.setAddress(request.address());
        employee.setCity(request.city());
        employee.setState(request.state());
        employee.setPincode(request.pincode());
        employee.setDepartmentId(EmployeeMappingSupport.blankToNull(request.departmentId()));
        employee.setDesignationId(EmployeeMappingSupport.blankToNull(request.designationId()));
        employee.setManagerId(EmployeeMappingSupport.blankToNull(request.managerId()));
        employee.setLocationId(EmployeeMappingSupport.blankToNull(request.locationId()));
        employee.setPreviousEmploymentId(previousEmploymentId);
        employee.setEmploymentType(employmentType);
        employee.setEmploymentStatus(startStatus);
        employee.setProbationMonths(request.probationMonths());
        employee.setJoiningDate(request.joiningDate());
        employee.setWorkLocation(request.workLocation());
        employee.setSalaryMonthly(request.salaryMonthly());
        employee.setBonusNote(request.bonusNote());
        employee.setEmergencyContactName(request.emergencyContactName());
        employee.setEmergencyContactPhone(request.emergencyContactPhone());
        employee.setBankName(request.bankName());
        employee.setBankAccountNumber(request.bankAccountNumber());
        employee.setIfscCode(upperOrNull(request.ifscCode()));
        employee.setBankAccountLast4(request.bankAccountNumber() != null
                ? EmployeeMappingSupport.last4(request.bankAccountNumber())
                : request.bankAccountLast4());
        employee.setPanLast4(request.pan() != null
                ? EmployeeMappingSupport.last4(request.pan().trim().toUpperCase(Locale.ROOT))
                : request.panLast4());
        employee.setPan(upperOrNull(request.pan()));
        employee.setUan(request.uan());
        employee.setEsiNumber(request.esiNumber());
        employee.setPfNumber(request.pfNumber());
        employee.setEpsEligible(request.epsEligible() == null ? Boolean.TRUE : request.epsEligible());
        employee.setPfExempt(request.pfExempt() == null ? Boolean.FALSE : request.pfExempt());
        employee.setCountry("India");
        Instant now = Instant.now();
        employee.setCreatedAt(now);
        employee.setUpdatedAt(now);
        return employee;
    }

    static void requireNonBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(message);
        }
    }

    static void requireStatus(String status) {
        if (!EmployeeMappingSupport.EMPLOYMENT_STATUSES.contains(status)) {
            throw new BusinessException("Invalid employment status \"" + status + "\".");
        }
    }

    static void requireEmploymentType(String type) {
        if (!EmployeeMappingSupport.EMPLOYMENT_TYPES.contains(type)) {
            throw new BusinessException("Invalid employment type \"" + type + "\".");
        }
    }

    static String upperOrNull(String value) {
        String trimmed = EmployeeMappingSupport.blankToNull(value);
        return trimmed == null ? null : trimmed.toUpperCase(Locale.ROOT);
    }
}
