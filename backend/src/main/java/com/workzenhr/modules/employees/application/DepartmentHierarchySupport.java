package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.infrastructure.DepartmentRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Department hierarchy (V15) for {@link OrganizationServiceImpl}: parent
 * existence, the circular-parent walk, the child-department delete guard and
 * nested tree assembly from the flat name-ordered list. Instantiated directly
 * by the facade (not a Spring bean), so every lookup still runs on the
 * facade's transaction thread; guards, messages and ordering are unchanged
 * from the pre-split facade.
 */
final class DepartmentHierarchySupport {

    private final DepartmentRepository departmentRepository;
    private final EmployeeRepository employeeRepository;

    DepartmentHierarchySupport(DepartmentRepository departmentRepository,
                               EmployeeRepository employeeRepository) {
        this.departmentRepository = departmentRepository;
        this.employeeRepository = employeeRepository;
    }

    /** Parent/reference resolution: a non-blank department id must resolve in-tenant. */
    void requireDepartmentIfPresent(String tenantId, String departmentId) {
        String value = EmployeeMappingSupport.blankToNull(departmentId);
        if (value != null && departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(value, tenantId).isEmpty()) {
            throw new BusinessException("Department not found.");
        }
    }

    /**
     * Circular-parent guard (V15): walks the proposed parent's chain upward
     * and refuses when it reaches this department — i.e. the proposed parent
     * is the department itself or one of its descendants. The visited set
     * terminates the walk on pre-existing cyclic data.
     */
    void assertNoDepartmentCycle(String tenantId, String departmentId, String proposedParentId) {
        if (proposedParentId == null) {
            return;
        }
        if (proposedParentId.equals(departmentId)) {
            throw new BusinessException("A department cannot be its own parent.");
        }
        Map<String, String> parentOf = new HashMap<>();
        List<Department> all = departmentRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId);
        for (Department d : all == null ? List.<Department>of() : all) {
            if (d.getId() != null) {
                parentOf.put(d.getId(), d.getParentId());
            }
        }
        Set<String> seen = new HashSet<>();
        String cursor = proposedParentId;
        while (cursor != null && seen.add(cursor)) {
            if (cursor.equals(departmentId)) {
                throw new BusinessException("This parent would create a circular department hierarchy.");
            }
            cursor = parentOf.get(cursor);
        }
    }

    /** Child-department delete guard (checked after the employee-assignment guard by the caller). */
    void requireNoChildDepartments(String tenantId, String departmentId) {
        if (departmentRepository.existsByTenantIdAndParentIdAndDeletedAtIsNull(tenantId, departmentId)) {
            throw new BusinessException("This department still has child departments.");
        }
    }

    /**
     * Nested department hierarchy (V15). Roots are departments whose parent
     * is null, points outside the live set (orphan after a parent delete is
     * impossible via the delete guard, but bad legacy data may exist), or is
     * the department itself. Children keep name order. Leftover nodes that
     * sit on a pre-existing parent cycle (only reachable through data that
     * pre-dates the guard) are appended as roots with the cycle edge cut, so
     * assembly always terminates and no department is dropped.
     */
    List<DepartmentTreeNodeDTO> departmentTree(String tenantId) {
        List<Department> departments = departmentRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId);
        if (departments == null) {
            departments = List.of();
        }

        Map<String, Department> byId = new HashMap<>();
        for (Department d : departments) {
            if (d.getId() != null) {
                byId.put(d.getId(), d);
            }
        }
        Map<String, List<Department>> childrenOf = new HashMap<>();
        List<Department> roots = new ArrayList<>();
        for (Department d : departments) {
            String parentId = d.getParentId();
            if (parentId == null || parentId.equals(d.getId()) || !byId.containsKey(parentId)) {
                roots.add(d);
            } else {
                childrenOf.computeIfAbsent(parentId, k -> new ArrayList<>()).add(d);
            }
        }

        Map<String, String> employeeNames = new HashMap<>();
        Set<String> visited = new HashSet<>();
        List<DepartmentTreeNodeDTO> tree = new ArrayList<>();
        for (Department root : roots) {
            DepartmentTreeNodeDTO node = buildTreeNode(tenantId, root, childrenOf, employeeNames, visited, new HashSet<>());
            if (node != null) {
                tree.add(node);
            }
        }
        // Cycle leftovers (bad pre-guard data): surface each unvisited node as a root.
        for (Department d : departments) {
            if (d.getId() != null && !visited.contains(d.getId())) {
                DepartmentTreeNodeDTO node = buildTreeNode(tenantId, d, childrenOf, employeeNames, visited, new HashSet<>());
                if (node != null) {
                    tree.add(node);
                }
            }
        }
        return tree;
    }

    private DepartmentTreeNodeDTO buildTreeNode(String tenantId, Department department,
                                                Map<String, List<Department>> childrenOf,
                                                Map<String, String> employeeNames,
                                                Set<String> visited, Set<String> path) {
        if (department.getId() == null || !path.add(department.getId())) {
            return null; // cycle edge cut (pre-existing bad data only)
        }
        visited.add(department.getId());
        List<DepartmentTreeNodeDTO> children = new ArrayList<>();
        List<Department> kids = childrenOf.get(department.getId());
        if (kids != null) {
            for (Department kid : kids) {
                DepartmentTreeNodeDTO child = buildTreeNode(tenantId, kid, childrenOf, employeeNames, visited, path);
                if (child != null) {
                    children.add(child);
                }
            }
        }
        path.remove(department.getId());
        long count = employeeRepository.countByTenantIdAndDeletedAtIsNullAndEmploymentStatusNotAndDepartmentId(
                tenantId, "EXITED", department.getId());
        return new DepartmentTreeNodeDTO(department.getId(), department.getName(), department.getDescription(),
                department.getHeadEmployeeId(), employeeName(tenantId, department.getHeadEmployeeId(), employeeNames),
                department.getLocation(), count, department.getParentId(), children);
    }

    private String employeeName(String tenantId, String employeeId, Map<String, String> cache) {
        if (employeeId == null) {
            return null;
        }
        if (cache.containsKey(employeeId)) {
            return cache.get(employeeId);
        }
        String name = employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(employeeId, tenantId)
                .map(EmployeeMappingSupport::fullName).orElse(null);
        cache.put(employeeId, name);
        return name;
    }
}
