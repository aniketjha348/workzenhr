package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.platform.tenant.EmployeeIdentificationPort;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Employees-owned adapter for {@link EmployeeIdentificationPort}: resolves a
 * device-supplied employee code to the live Workzen employee carrying it.
 * Tenant-scoped and ignores soft-deleted rows, so a code can never resolve
 * across tenants or to a removed employee.
 */
@Component
public class EmployeeIdentificationPortAdapter implements EmployeeIdentificationPort {

    private final EmployeeRepository employeeRepository;

    public EmployeeIdentificationPortAdapter(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
    }

    @Override
    public Optional<String> findIdByTenantIdAndEmployeeCode(String tenantId, String employeeCode) {
        if (tenantId == null || tenantId.isBlank() || employeeCode == null || employeeCode.isBlank()) {
            return Optional.empty();
        }
        return employeeRepository
                .findByTenantIdAndEmployeeCodeAndDeletedAtIsNull(tenantId, employeeCode.trim())
                .map(Employee::getId);
    }
}
