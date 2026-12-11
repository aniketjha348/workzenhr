package com.workzenhr.modules.employees.application;

import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.infrastructure.DepartmentRepository;
import com.workzenhr.modules.employees.infrastructure.DesignationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Org chart (TS {@code getOrgChart}): flat node list + departments, exactly
 * the {@link OrgChartResponse} wire shape. The UI derives the tree from it:
 * roots are nodes whose managerId is null or outside the returned node set,
 * children are nodes grouped by managerId (TS OrgChartSection), rendering
 * with its own visited-set cycle guard. This impl mirrors that: every
 * non-EXITED tenant employee is returned once (repo order preserved), and
 * each manager chain is walked with a visited set so cyclic manager data
 * terminates instead of looping; cycle members simply have no root above
 * them client-side. No nodes are fabricated or dropped. Department entries
 * carry the V15 {@code parentId} so the UI can nest departments alongside
 * the reporting graph.
 */
@Service
@Transactional(readOnly = true)
public class OrgChartServiceImpl implements OrgChartService {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;

    public OrgChartServiceImpl(EmployeeRepository employeeRepository,
                               DepartmentRepository departmentRepository,
                               DesignationRepository designationRepository) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
    }

    @Override
    public OrgChartResponse getOrgChart(EmployeeActorContext ctx) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        List<Employee> employees = employeeRepository
                .findByTenantIdAndDeletedAtIsNullAndEmploymentStatusNotOrderByDepartmentIdAscFirstNameAscLastNameAsc(tenantId, "EXITED");
        List<Department> departments = departmentRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId);
        List<Designation> designations = designationRepository.findByTenantIdAndDeletedAtIsNullOrderByTitleAsc(tenantId);

        Map<String, String> deptNames = new HashMap<>();
        if (departments != null) {
            for (Department d : departments) {
                if (d.getId() != null) {
                    deptNames.put(d.getId(), d.getName());
                }
            }
        }
        Map<String, String> designationTitles = new HashMap<>();
        if (designations != null) {
            for (Designation d : designations) {
                if (d.getId() != null) {
                    designationTitles.put(d.getId(), d.getTitle());
                }
            }
        }

        List<Employee> rows = employees == null ? List.of() : employees;
        // Cycle-safe sanity walk (visited set per chain); result is intentionally
        // not used to drop nodes - see class Javadoc.
        Map<String, String> managerOf = new HashMap<>();
        Set<String> ids = new HashSet<>();
        for (Employee e : rows) {
            if (e.getId() != null) {
                ids.add(e.getId());
                managerOf.put(e.getId(), e.getManagerId());
            }
        }
        for (Employee e : rows) {
            Set<String> visited = new HashSet<>();
            String cursor = e.getManagerId();
            while (cursor != null && ids.contains(cursor) && visited.add(cursor)) {
                cursor = managerOf.get(cursor);
            }
        }

        List<OrgChartNodeDTO> nodes = new ArrayList<>(rows.size());
        for (Employee e : rows) {
            nodes.add(new OrgChartNodeDTO(
                    e.getId(),
                    EmployeeMappingSupport.fullName(e),
                    e.getEmployeeCode(),
                    e.getDesignationId() == null ? null : designationTitles.get(e.getDesignationId()),
                    e.getDepartmentId() == null ? null : deptNames.get(e.getDepartmentId()),
                    e.getManagerId()));
        }

        List<OrgChartDepartmentDTO> departmentDtos = new ArrayList<>();
        if (departments != null) {
            for (Department d : departments) {
                departmentDtos.add(new OrgChartDepartmentDTO(d.getId(), d.getName(), d.getHeadEmployeeId(), d.getParentId()));
            }
        }
        return new OrgChartResponse(nodes, departmentDtos);
    }
}
