package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.platform.tenant.EmployeeTaxIdentityPort;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Employees-owned adapter for {@link EmployeeTaxIdentityPort}: exposes the
 * employee name + PAN the 24Q-shaped payroll export needs without payroll
 * importing the employees module. Tenant-scoped; soft-deleted rows are
 * never returned; blank values stay null.
 */
@Component
public class EmployeeTaxIdentityPortAdapter implements EmployeeTaxIdentityPort {

    private final EmployeeRepository employeeRepository;

    public EmployeeTaxIdentityPortAdapter(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
    }

    @Override
    public Map<String, TaxIdentity> identitiesById(String tenantId, Iterable<String> employeeIds) {
        Map<String, TaxIdentity> result = new LinkedHashMap<>();
        if (tenantId == null || tenantId.isBlank() || employeeIds == null) {
            return result;
        }
        for (Employee employee : employeeRepository.findByIdInAndTenantIdAndDeletedAtIsNull(employeeIds, tenantId)) {
            if (employee != null && employee.getId() != null) {
                result.put(employee.getId(), new TaxIdentity(employee.getId(), fullName(employee),
                        blankToNull(employee.getPan()), blankToNull(employee.getDateOfBirth())));
            }
        }
        return result;
    }

    /** First + last name joined with a single space; null when both parts are blank. */
    private static String fullName(Employee employee) {
        String first = employee.getFirstName() == null ? "" : employee.getFirstName().trim();
        String last = employee.getLastName() == null ? "" : employee.getLastName().trim();
        String joined = (first + " " + last).trim();
        return joined.isEmpty() ? null : joined;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
