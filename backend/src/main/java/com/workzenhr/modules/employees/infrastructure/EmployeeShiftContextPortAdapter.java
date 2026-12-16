package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.platform.tenant.EmployeeShiftContextPort;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Employees-owned adapter for {@link EmployeeShiftContextPort}: exposes the
 * org dimensions attendance needs for shift resolution (department, office
 * location, designation, legacy {@code shiftId}) without attendance importing
 * this module. Tenant-scoped via
 * {@link EmployeeRepository#findByIdAndTenantIdAndDeletedAtIsNull};
 * soft-deleted rows are never returned, so a soft-deleted or foreign-tenant
 * employee yields {@link Optional#empty()} and the caller falls back to an
 * employee-only context. Employment status is not filtered (see the port doc).
 *
 * <p>{@code teamIds} is always {@code List.of()}: the model has no
 * employee-to-team membership ({@code Employee} has no team link, {@code Team}
 * has only {@code departmentId}/{@code leadEmployeeId} and no member list, and
 * there is no join table), and this slice deliberately does not invent one.
 * The free-text {@code workLocation} is likewise not mapped — only the
 * {@code locationId} OfficeLocation FK feeds the LOCATION tier.
 */
@Component
public class EmployeeShiftContextPortAdapter implements EmployeeShiftContextPort {

    private final EmployeeRepository employeeRepository;

    public EmployeeShiftContextPortAdapter(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
    }

    @Override
    public Optional<EmployeeShiftContext> fetch(String tenantId, String employeeId) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()) {
            return Optional.empty();
        }
        return employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(employeeId, tenantId)
                .map(employee -> new EmployeeShiftContext(
                        employee.getId(),
                        employee.getDepartmentId(),
                        List.of(),
                        employee.getLocationId(),
                        employee.getDesignationId(),
                        employee.getShiftId()));
    }
}
