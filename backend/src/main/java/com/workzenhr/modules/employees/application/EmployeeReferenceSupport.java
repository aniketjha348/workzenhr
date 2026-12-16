package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.infrastructure.DepartmentRepository;
import com.workzenhr.modules.employees.infrastructure.DesignationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.modules.employees.infrastructure.OfficeLocationRepository;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Read-only reference guards for {@link EmployeeServiceImpl}: tenant-scoped
 * employee lookup, existence checks for the optional department /
 * designation / manager / location references, and the manager-cycle walk.
 * Instantiated directly by the facade (not a Spring bean), so every lookup
 * still runs on the facade's transaction thread inside its transaction;
 * the guards themselves (when they fire, and their messages) are unchanged.
 */
final class EmployeeReferenceSupport {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    /** Optional (V15): null in legacy unit tests skips the location check. */
    private final OfficeLocationRepository officeLocationRepository;

    EmployeeReferenceSupport(EmployeeRepository employeeRepository,
                             DepartmentRepository departmentRepository,
                             DesignationRepository designationRepository,
                             OfficeLocationRepository officeLocationRepository) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.officeLocationRepository = officeLocationRepository;
    }

    Employee requireEmployee(String tenantId, String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("Employee not found.");
        }
        return employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException("Employee not found."));
    }

    void requireDepartmentIfPresent(String tenantId, String departmentId) {
        String value = EmployeeMappingSupport.blankToNull(departmentId);
        if (value != null && departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(value, tenantId).isEmpty()) {
            throw new BusinessException("Department not found.");
        }
    }

    void requireDesignationIfPresent(String tenantId, String designationId) {
        String value = EmployeeMappingSupport.blankToNull(designationId);
        if (value != null && designationRepository.findByIdAndTenantIdAndDeletedAtIsNull(value, tenantId).isEmpty()) {
            throw new BusinessException("Designation not found.");
        }
    }

    void requireManagerIfPresent(String tenantId, String managerId) {
        String value = EmployeeMappingSupport.blankToNull(managerId);
        if (value != null && employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(value, tenantId).isEmpty()) {
            throw new BusinessException("Manager not found.");
        }
    }

    /**
     * Office-location existence (V15 locationId). A null repository (legacy
     * direct construction in unit tests) skips the check, mirroring the
     * seat-port fail-open precedent; production always wires the repository.
     */
    void requireLocationIfPresent(String tenantId, String locationId) {
        String value = EmployeeMappingSupport.blankToNull(locationId);
        if (value == null || officeLocationRepository == null) {
            return;
        }
        if (officeLocationRepository.findByIdAndTenantIdAndDeletedAtIsNull(value, tenantId).isEmpty()) {
            throw new BusinessException("Location not found.");
        }
    }

    /** Walk the proposed manager's chain upward; refuse if it reaches this employee (TS wouldCreateManagerCycle). */
    void rejectManagerCycle(String tenantId, String employeeId, String newManagerId) {
        List<Employee> all = employeeRepository.findByTenantIdAndDeletedAtIsNullOrderByFirstNameAscLastNameAsc(tenantId);
        Map<String, String> managerOf = new HashMap<>();
        if (all != null) {
            for (Employee e : all) {
                if (e.getId() != null) {
                    managerOf.put(e.getId(), e.getManagerId());
                }
            }
        }
        Set<String> seen = new HashSet<>();
        String cursor = newManagerId;
        while (cursor != null && seen.add(cursor)) {
            if (cursor.equals(employeeId)) {
                throw new BusinessException("This manager would create a circular reporting line.");
            }
            cursor = managerOf.get(cursor);
        }
    }
}
