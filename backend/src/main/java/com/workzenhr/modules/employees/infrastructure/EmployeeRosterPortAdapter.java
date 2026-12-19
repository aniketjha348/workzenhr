package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.platform.tenant.EmployeeRosterPort;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Employees-owned adapter for {@link EmployeeRosterPort}: one batched
 * employee query plus one department query for the whole tenant; no per-row
 * lookups.
 */
@Component
public class EmployeeRosterPortAdapter implements EmployeeRosterPort {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;

    public EmployeeRosterPortAdapter(EmployeeRepository employeeRepository,
                                     DepartmentRepository departmentRepository) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
    }

    @Override
    public List<RosterMember> roster(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return List.of();
        }
        List<Employee> employees =
                employeeRepository.findByTenantIdAndDeletedAtIsNullOrderByFirstNameAscLastNameAsc(tenantId);
        if (employees == null || employees.isEmpty()) {
            return List.of();
        }
        Set<String> departmentIds = new LinkedHashSet<>();
        for (Employee employee : employees) {
            if (employee != null && employee.getDepartmentId() != null
                    && !employee.getDepartmentId().isBlank()) {
                departmentIds.add(employee.getDepartmentId());
            }
        }
        Map<String, String> departmentNames = new HashMap<>();
        if (!departmentIds.isEmpty()) {
            for (Department department : departmentRepository.findAllById(new ArrayList<>(departmentIds))) {
                if (department != null && department.getId() != null
                        && tenantId.equals(department.getTenantId())
                        && department.getDeletedAt() == null
                        && department.getName() != null) {
                    departmentNames.put(department.getId(), department.getName());
                }
            }
        }
        List<RosterMember> rows = new ArrayList<>(employees.size());
        for (Employee employee : employees) {
            if (employee == null || employee.getId() == null) {
                continue;
            }
            String first = employee.getFirstName() == null ? "" : employee.getFirstName().trim();
            String last = employee.getLastName() == null ? "" : employee.getLastName().trim();
            rows.add(new RosterMember(
                    employee.getId(),
                    (first + " " + last).trim(),
                    employee.getEmployeeCode(),
                    employee.getDepartmentId() == null ? null : departmentNames.get(employee.getDepartmentId()),
                    employee.getShiftId(),
                    employee.getDepartmentId(),
                    employee.getLocationId(),
                    employee.getDesignationId()));
        }
        return rows;
    }
}
