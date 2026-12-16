package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.EmployeeEvent;
import com.workzenhr.platform.tenant.ProbationCandidate;
import com.workzenhr.platform.tenant.ProbationConfirmResult;
import com.workzenhr.platform.tenant.ProbationDirectoryPort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Employees-owned adapter for {@link ProbationDirectoryPort}.
 *
 * <p>Read side: one query for the tenant's live {@code PROBATION} rows plus two
 * name lookups (departments, designations) — no per-employee query. Write side:
 * the status-guarded conditional update in {@link EmployeeRepository} plus the
 * append-only employee event, both in the caller's transaction.
 */
@Component
@Transactional
public class ProbationDirectoryAdapter implements ProbationDirectoryPort {

    private static final String STATUS_PROBATION = "PROBATION";

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final EmployeeEventRepository eventRepository;

    public ProbationDirectoryAdapter(EmployeeRepository employeeRepository,
                                     DepartmentRepository departmentRepository,
                                     DesignationRepository designationRepository,
                                     EmployeeEventRepository eventRepository) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.eventRepository = eventRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProbationCandidate> findOnProbation(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return List.of();
        }
        List<Employee> employees = employeeRepository
                .findByTenantIdAndDeletedAtIsNullAndEmploymentStatusOrderByFirstNameAscLastNameAsc(
                        tenantId, STATUS_PROBATION);
        if (employees == null || employees.isEmpty()) {
            return List.of();
        }
        Map<String, String> departmentNames = departmentNames(tenantId);
        Map<String, String> designationTitles = designationTitles(tenantId);
        List<ProbationCandidate> rows = new ArrayList<>(employees.size());
        for (Employee employee : employees) {
            if (employee == null || employee.getId() == null) {
                continue;
            }
            rows.add(new ProbationCandidate(
                    employee.getId(),
                    fullName(employee),
                    employee.getEmployeeCode(),
                    employee.getDesignationId() == null ? null : designationTitles.get(employee.getDesignationId()),
                    employee.getDepartmentId() == null ? null : departmentNames.get(employee.getDepartmentId()),
                    employee.getJoiningDate(),
                    employee.getProbationMonths(),
                    employee.getConfirmedAt() != null));
        }
        return rows;
    }

    @Override
    public ProbationConfirmResult confirmProbation(String tenantId, String employeeId,
                                                   Instant confirmedAt, String detail, String actorEmail) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()) {
            return ProbationConfirmResult.notFound();
        }
        Optional<Employee> found = employeeRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(employeeId, tenantId);
        if (found.isEmpty()) {
            return ProbationConfirmResult.notFound();
        }
        Employee employee = found.get();
        String name = fullName(employee);
        if (!STATUS_PROBATION.equals(employee.getEmploymentStatus())) {
            return ProbationConfirmResult.notOnProbation(name, employee.getEmployeeCode());
        }
        Instant now = Instant.now();
        int updated = employeeRepository.confirmProbation(
                tenantId, employeeId, confirmedAt == null ? now : confirmedAt, now);
        if (updated != 1) {
            // Lost a concurrent claim: another request already transitioned the row.
            return ProbationConfirmResult.notOnProbation(name, employee.getEmployeeCode());
        }
        EmployeeEvent event = new EmployeeEvent();
        event.setTenantId(tenantId);
        event.setEmployeeId(employeeId);
        event.setType("STATUS_CHANGE");
        event.setDetail(detail);
        event.setActorEmail(actorEmail);
        event.setCreatedAt(Instant.now());
        eventRepository.save(event);
        return ProbationConfirmResult.confirmed(name, employee.getEmployeeCode());
    }

    private static String fullName(Employee employee) {
        String first = employee.getFirstName() == null ? "" : employee.getFirstName().trim();
        String last = employee.getLastName() == null ? "" : employee.getLastName().trim();
        return (first + " " + last).trim();
    }

    private Map<String, String> departmentNames(String tenantId) {
        Map<String, String> names = new HashMap<>();
        List<Department> departments =
                departmentRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId);
        if (departments != null) {
            for (Department department : departments) {
                if (department != null && department.getId() != null) {
                    names.put(department.getId(), department.getName());
                }
            }
        }
        return names;
    }

    private Map<String, String> designationTitles(String tenantId) {
        Map<String, String> titles = new HashMap<>();
        List<Designation> designations =
                designationRepository.findByTenantIdAndDeletedAtIsNullOrderByTitleAsc(tenantId);
        if (designations != null) {
            for (Designation designation : designations) {
                if (designation != null && designation.getId() != null) {
                    titles.put(designation.getId(), designation.getTitle());
                }
            }
        }
        return titles;
    }
}
