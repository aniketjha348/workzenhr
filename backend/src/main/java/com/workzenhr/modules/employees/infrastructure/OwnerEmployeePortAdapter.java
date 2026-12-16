package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.employees.application.EmployeeMappingSupport;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.platform.tenant.OwnerEmployeePort;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Employees-owned adapter for {@link OwnerEmployeePort}: the first employee
 * record of a self-serve workspace (the owner), created in the tenant
 * provisioning transaction so the owner login can be linked to it.
 *
 * <p>Minimal but valid employee master data only: code via the same
 * {@code EMP-n} generator the manual create/import paths use, ACTIVE /
 * FULL_TIME, country default, PF/EPS defaults. No department, designation or
 * salary is invented — HR fills those in after signup.
 */
@Component
public class OwnerEmployeePortAdapter implements OwnerEmployeePort {

    private final EmployeeRepository employeeRepository;

    public OwnerEmployeePortAdapter(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
    }

    @Override
    @Transactional
    public OwnerEmployeeFacts provisionOwner(String tenantId, String email, String fullName,
                                             String joiningDateIso, String departmentId,
                                             String designationId, String locationId) {
        if (tenantId == null || tenantId.isBlank() || email == null || email.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "A tenant and owner email are required to create the owner profile.");
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);

        // Idempotency: a replay (or an operator who already created the
        // profile) returns the existing live row instead of failing.
        var existing = employeeRepository
                .findByTenantIdAndEmailIgnoreCaseAndDeletedAtIsNull(tenantId, normalizedEmail);
        if (existing.isPresent()) {
            Employee employee = existing.get();
            return new OwnerEmployeeFacts(employee.getId(), employee.getEmployeeCode(),
                    displayName(employee.getFirstName(), employee.getLastName()));
        }

        String name = fullName == null ? "" : fullName.trim();
        String firstName = name.isEmpty() ? "Owner" : firstToken(name);
        String lastName = name.isEmpty() ? "" : restOfName(name);

        String joiningDate = normalizedDate(joiningDateIso, tenantId);
        String employeeCode = EmployeeMappingSupport.nextEmployeeCode(
                employeeRepository.findAllEmployeeCodesByTenantId(tenantId));

        Employee employee = new Employee();
        employee.setTenantId(tenantId);
        employee.setEmployeeCode(employeeCode);
        employee.setFirstName(firstName);
        employee.setLastName(lastName);
        employee.setEmail(normalizedEmail);
        employee.setCountry("India");
        employee.setEmploymentStatus("ACTIVE");
        employee.setEmploymentType("FULL_TIME");
        employee.setJoiningDate(joiningDate);
        employee.setDepartmentId(blankToNull(departmentId));
        employee.setDesignationId(blankToNull(designationId));
        employee.setLocationId(blankToNull(locationId));
        employee.setEpsEligible(Boolean.TRUE);
        employee.setPfExempt(Boolean.FALSE);
        Instant now = Instant.now();
        employee.setCreatedAt(now);
        employee.setUpdatedAt(now);
        Employee saved = employeeRepository.save(employee);

        return new OwnerEmployeeFacts(saved.getId(), saved.getEmployeeCode(),
                displayName(firstName, lastName));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static String normalizedDate(String value, String tenantId) {
        String fallback = com.workzenhr.platform.tenant.TenantDates.today(tenantId).toString();
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return LocalDate.parse(value.trim()).toString();
        } catch (DateTimeParseException ex) {
            return fallback;
        }
    }

    private static String firstToken(String name) {
        int space = name.indexOf(' ');
        return space < 0 ? name : name.substring(0, space);
    }

    private static String restOfName(String name) {
        int space = name.indexOf(' ');
        return space < 0 ? "" : name.substring(space + 1).trim();
    }

    private static String displayName(String first, String last) {
        return ((first == null ? "" : first.trim()) + " " + (last == null ? "" : last.trim())).trim();
    }
}
