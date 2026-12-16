package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.platform.tenant.EmployeeProfilePort;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Employees-owned adapter for {@link EmployeeProfilePort}: tenant-scoped
 * profile facts for other modules (documents/letters, leave, expenses,
 * attendance) that need employee names/codes and letter placeholder data
 * without importing this module.
 *
 * <p>Every batch lookup is bounded to the requested ids: one employee query,
 * one department query, one designation query and one manager-name query per
 * call, never a per-row N+1.
 */
@Component
public class EmployeeProfilePortAdapter implements EmployeeProfilePort {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;

    public EmployeeProfilePortAdapter(EmployeeRepository employeeRepository,
                                      DepartmentRepository departmentRepository,
                                      DesignationRepository designationRepository) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
    }

    @Override
    public Optional<EmployeeProfile> profileById(String tenantId, String employeeId) {
        if (isBlank(tenantId) || isBlank(employeeId)) {
            return Optional.empty();
        }
        Map<String, EmployeeProfile> found = profilesById(tenantId, List.of(employeeId));
        return Optional.ofNullable(found.get(employeeId));
    }

    @Override
    public Map<String, EmployeeProfile> profilesById(String tenantId, Iterable<String> employeeIds) {
        Map<String, EmployeeProfile> result = new LinkedHashMap<>();
        if (isBlank(tenantId) || employeeIds == null) {
            return result;
        }
        Set<String> requested = new LinkedHashSet<>();
        for (String id : employeeIds) {
            if (!isBlank(id)) {
                requested.add(id);
            }
        }
        if (requested.isEmpty()) {
            return result;
        }
        List<Employee> employees =
                employeeRepository.findByIdInAndTenantIdAndDeletedAtIsNull(requested, tenantId);
        if (employees == null || employees.isEmpty()) {
            return result;
        }
        Map<String, Employee> byId = new HashMap<>();
        Set<String> departmentIds = new LinkedHashSet<>();
        Set<String> designationIds = new LinkedHashSet<>();
        Set<String> managerIds = new LinkedHashSet<>();
        for (Employee employee : employees) {
            if (employee == null || employee.getId() == null) {
                continue;
            }
            byId.put(employee.getId(), employee);
            if (!isBlank(employee.getDepartmentId())) {
                departmentIds.add(employee.getDepartmentId());
            }
            if (!isBlank(employee.getDesignationId())) {
                designationIds.add(employee.getDesignationId());
            }
            if (!isBlank(employee.getManagerId())) {
                managerIds.add(employee.getManagerId());
            }
        }
        Map<String, String> departmentNames = departmentNames(tenantId, departmentIds);
        Map<String, String> designationTitles = designationTitles(tenantId, designationIds);
        Map<String, String> managerNames = managerNames(tenantId, managerIds);
        for (String id : requested) {
            Employee employee = byId.get(id);
            if (employee == null) {
                continue;
            }
            result.put(id, new EmployeeProfile(
                    employee.getId(),
                    displayName(employee),
                    employee.getEmployeeCode(),
                    employee.getEmail(),
                    employee.getDesignationId() == null ? null : designationTitles.get(employee.getDesignationId()),
                    employee.getDepartmentId() == null ? null : departmentNames.get(employee.getDepartmentId()),
                    employee.getJoiningDate(),
                    employee.getExitDate(),
                    employee.getManagerId() == null ? null : managerNames.get(employee.getManagerId()),
                    employee.getSalaryMonthly(),
                    employee.getEmploymentStatus()));
        }
        return result;
    }

    private Map<String, String> departmentNames(String tenantId, Set<String> ids) {
        Map<String, String> names = new HashMap<>();
        if (ids.isEmpty()) {
            return names;
        }
        for (Department department : departmentRepository.findAllById(new ArrayList<>(ids))) {
            if (department != null && department.getId() != null
                    && tenantId.equals(department.getTenantId())
                    && department.getDeletedAt() == null
                    && !isBlank(department.getName())) {
                names.put(department.getId(), department.getName());
            }
        }
        return names;
    }

    private Map<String, String> designationTitles(String tenantId, Set<String> ids) {
        Map<String, String> titles = new HashMap<>();
        if (ids.isEmpty()) {
            return titles;
        }
        for (Designation designation : designationRepository.findAllById(new ArrayList<>(ids))) {
            if (designation != null && designation.getId() != null
                    && tenantId.equals(designation.getTenantId())
                    && designation.getDeletedAt() == null
                    && !isBlank(designation.getTitle())) {
                titles.put(designation.getId(), designation.getTitle());
            }
        }
        return titles;
    }

    private Map<String, String> managerNames(String tenantId, Set<String> managerIds) {
        Map<String, String> names = new HashMap<>();
        if (managerIds.isEmpty()) {
            return names;
        }
        for (Employee manager : employeeRepository.findByIdInAndTenantIdAndDeletedAtIsNull(managerIds, tenantId)) {
            if (manager != null && manager.getId() != null) {
                names.put(manager.getId(), displayName(manager));
            }
        }
        return names;
    }

    private static String displayName(Employee employee) {
        String first = employee.getFirstName() == null ? "" : employee.getFirstName().trim();
        String last = employee.getLastName() == null ? "" : employee.getLastName().trim();
        return (first + " " + last).trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
