package com.workzenhr.modules.employees.application;

import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.infrastructure.DepartmentRepository;
import com.workzenhr.modules.employees.infrastructure.DesignationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Unit tests (Mockito, no Spring/DB) for {@link OrgChartServiceImpl}. */
class OrgChartServiceImplTest {

    private EmployeeRepository employeeRepository;
    private OrgChartServiceImpl service;

    private static final EmployeeActorContext CTX = new EmployeeActorContext(
            "tenant-1", "hr@example.com", "HR_ADMIN", "user-1", null, List.of());

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        DepartmentRepository departmentRepository = mock(DepartmentRepository.class);
        DesignationRepository designationRepository = mock(DesignationRepository.class);
        service = new OrgChartServiceImpl(employeeRepository, departmentRepository, designationRepository);

        Department dept = new Department();
        dept.setId("dept-1");
        dept.setTenantId("tenant-1");
        dept.setName("Engineering");
        when(departmentRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(anyString()))
                .thenReturn(List.of(dept));

        Designation desig = new Designation();
        desig.setId("desig-1");
        desig.setTenantId("tenant-1");
        desig.setTitle("SDE");
        when(designationRepository.findByTenantIdAndDeletedAtIsNullOrderByTitleAsc(anyString()))
                .thenReturn(List.of(desig));
    }

    private static Employee employee(String id, String first, String last, String managerId) {
        Employee e = new Employee();
        e.setId(id);
        e.setTenantId("tenant-1");
        e.setEmployeeCode("EMP-" + id);
        e.setFirstName(first);
        e.setLastName(last);
        e.setDepartmentId("dept-1");
        e.setDesignationId("desig-1");
        e.setManagerId(managerId);
        return e;
    }

    /** Roots/children derivation exactly as the TS OrgChartSection UI does it. */
    private static Map<String, List<OrgChartNodeDTO>> rootsAndChildren(List<OrgChartNodeDTO> nodes) {
        Set<String> byId = new HashSet<>();
        for (OrgChartNodeDTO n : nodes) {
            byId.add(n.id());
        }
        Map<String, List<OrgChartNodeDTO>> kids = new HashMap<>();
        List<OrgChartNodeDTO> roots = new ArrayList<>();
        for (OrgChartNodeDTO n : nodes) {
            if (n.managerId() != null && byId.contains(n.managerId())) {
                kids.computeIfAbsent(n.managerId(), k -> new ArrayList<>()).add(n);
            } else {
                roots.add(n);
            }
        }
        kids.put("__roots__", roots);
        return kids;
    }

    @Test
    void rootsAreNullOrOutsideManagerChildrenGroupedByManager() {
        when(employeeRepository.findByTenantIdAndDeletedAtIsNullAndEmploymentStatusNotOrderByDepartmentIdAscFirstNameAscLastNameAsc(
                eq("tenant-1"), eq("EXITED")))
                .thenReturn(List.of(
                        employee("1", "Ceo", "Boss", null),
                        employee("2", "Mid", "Mgr", "1"),
                        employee("3", "Leaf", "One", "2"),
                        employee("4", "Orphan", "Node", "ghost-manager")));

        OrgChartResponse response = service.getOrgChart(CTX);

        assertEquals(4, response.nodes().size());
        assertEquals(1, response.departments().size());
        assertEquals("Engineering", response.nodes().get(0).departmentName());
        assertEquals("SDE", response.nodes().get(0).designationTitle());

        Map<String, List<OrgChartNodeDTO>> tree = rootsAndChildren(response.nodes());
        List<String> rootIds = tree.get("__roots__").stream().map(OrgChartNodeDTO::id).sorted().toList();
        assertEquals(List.of("1", "4"), rootIds, "roots = null manager or manager outside the set");
        assertEquals(List.of("2"), tree.get("1").stream().map(OrgChartNodeDTO::id).toList());
        assertEquals(List.of("3"), tree.get("2").stream().map(OrgChartNodeDTO::id).toList());
        assertTrue(tree.get("3") == null);
    }

    @Test
    void cyclicManagerDataTerminatesAndReturnsAllNodes() {
        when(employeeRepository.findByTenantIdAndDeletedAtIsNullAndEmploymentStatusNotOrderByDepartmentIdAscFirstNameAscLastNameAsc(
                eq("tenant-1"), eq("EXITED")))
                .thenReturn(List.of(
                        employee("a", "A", "Cycle", "b"),
                        employee("b", "B", "Cycle", "a"),
                        employee("c", "C", "Root", null)));

        OrgChartResponse response = service.getOrgChart(CTX);

        assertEquals(3, response.nodes().size());
        assertEquals(null, response.departments().get(0).parentId(), "flat departments stay roots until parentId is set (V15)");
        Map<String, List<OrgChartNodeDTO>> tree = rootsAndChildren(response.nodes());
        assertEquals(List.of("c"), tree.get("__roots__").stream().map(OrgChartNodeDTO::id).toList());
    }
}
