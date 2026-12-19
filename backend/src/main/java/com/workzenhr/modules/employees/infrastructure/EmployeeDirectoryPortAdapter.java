package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Employees-owned adapter for {@link EmployeeDirectoryPort}: batch display
 * lookups for modules (performance, platformadmin) that must not import this
 * module. Every read is tenant-scoped and ignores soft-deleted rows.
 */
@Component
public class EmployeeDirectoryPortAdapter implements EmployeeDirectoryPort {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;

    public EmployeeDirectoryPortAdapter(EmployeeRepository employeeRepository,
                                        DepartmentRepository departmentRepository) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
    }

    @Override
    public Map<String, EmployeeSummary> summariesById(String tenantId, Iterable<String> employeeIds) {
        Map<String, EmployeeSummary> result = new LinkedHashMap<>();
        if (tenantId == null || tenantId.isBlank() || employeeIds == null) {
            return result;
        }
        Map<String, Employee> byId = new HashMap<>();
        for (Employee employee : employeeRepository.findByIdInAndTenantIdAndDeletedAtIsNull(employeeIds, tenantId)) {
            if (employee != null && employee.getId() != null) {
                byId.put(employee.getId(), employee);
            }
        }
        for (String id : employeeIds) {
            Employee employee = id == null ? null : byId.get(id);
            if (employee != null) {
                String first = employee.getFirstName() == null ? "" : employee.getFirstName().trim();
                String last = employee.getLastName() == null ? "" : employee.getLastName().trim();
                String displayName = (first + " " + last).trim();
                result.put(employee.getId(),
                        new EmployeeSummary(employee.getId(), displayName, employee.getEmployeeCode()));
            }
        }
        return result;
    }

    @Override
    public boolean isLiveEmployee(String tenantId, String employeeId) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()) {
            return false;
        }
        return employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(employeeId, tenantId).isPresent();
    }

    @Override
    public boolean isActiveEmployee(String tenantId, String employeeId) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()) {
            return false;
        }
        return employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(employeeId, tenantId)
                .map(Employee::getEmploymentStatus)
                .map(status -> !"EXITED".equals(status))
                .orElse(false);
    }

    @Override
    public java.util.List<EmployeeSummary> listSummaries(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return java.util.List.of();
        }
        return employeeRepository.findByTenantIdAndDeletedAtIsNullOrderByFirstNameAscLastNameAsc(tenantId).stream()
                .filter(employee -> employee != null && employee.getId() != null)
                .map(employee -> new EmployeeSummary(employee.getId(),
                        ((employee.getFirstName() == null ? "" : employee.getFirstName().trim()) + " "
                                + (employee.getLastName() == null ? "" : employee.getLastName().trim())).trim(),
                        employee.getEmployeeCode()))
                .toList();
    }

    @Override
    public long countActiveEmployees(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return 0;
        }
        // "Active" seats exclude EXITED employees (TS seat-enforcement count:
        // deletedAt null AND employmentStatus != EXITED) — an exited employee
        // must not keep consuming a billable seat.
        return employeeRepository.countByTenantIdAndDeletedAtIsNullAndEmploymentStatusNot(tenantId, "EXITED");
    }

    @Override
    public java.util.List<String> directReportIds(String tenantId, String managerEmployeeId) {
        if (tenantId == null || tenantId.isBlank() || managerEmployeeId == null || managerEmployeeId.isBlank()) {
            return java.util.List.of();
        }
        return employeeRepository.findByTenantIdAndManagerIdAndDeletedAtIsNull(tenantId, managerEmployeeId).stream()
                .map(Employee::getId)
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    @Override
    public Optional<String> departmentIdOf(String tenantId, String employeeId) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()) {
            return Optional.empty();
        }
        return employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(employeeId, tenantId)
                .map(Employee::getDepartmentId)
                .filter(id -> id != null && !id.isBlank());
    }

    @Override
    public Optional<String> departmentName(String tenantId, String departmentId) {
        if (tenantId == null || tenantId.isBlank() || departmentId == null || departmentId.isBlank()) {
            return Optional.empty();
        }
        return departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(departmentId, tenantId)
                .map(Department::getName);
    }

    @Override
    public Optional<AudienceFacts> audienceFacts(String tenantId, String employeeId) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()) {
            return Optional.empty();
        }
        return employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(employeeId, tenantId)
                .map(employee -> new AudienceFacts(
                        employee.getDepartmentId(),
                        employee.getLocationId(),
                        employee.getDesignationId()));
    }
}
