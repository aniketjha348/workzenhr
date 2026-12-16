package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.EmployeeEvent;
import com.workzenhr.modules.employees.infrastructure.DepartmentRepository;
import com.workzenhr.modules.employees.infrastructure.DesignationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeEventRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.platform.tenant.EmployeeDocumentHistoryPort;
import com.workzenhr.platform.tenant.EmployeeSalaryHistoryPort;
import com.workzenhr.platform.tenant.EssLeaveBalanceData;
import com.workzenhr.platform.tenant.EssLeavePort;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Read-side assembly for {@link EmployeeServiceImpl}: department/designation
 * name maps, manager-name resolution (with the caller's cache), DTO building,
 * detail events, and the leave-balance section wiring. Repository reads run
 * on the facade's transaction thread; this class is instantiated directly
 * (not a Spring bean), so it adds no proxy and no transaction boundary of
 * its own. Writes (events, saves) stay in the facade.
 */
final class EmployeeDetailSupport {

    private static final int MAX_EVENT_ROWS = 20;

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final EmployeeEventRepository eventRepository;
    /** Optional: leave balances for the detail page (null in unit tests). */
    private final EssLeavePort essLeavePort;
    /**
     * Optional (round 2): custom fields for the detail page. Null in legacy
     * constructions — detail then carries {@code customFields == null}
     * ("not loaded"), distinct from a wired-but-empty section.
     */
    private final CustomFieldService customFieldService;

    EmployeeDetailSupport(EmployeeRepository employeeRepository,
                          DepartmentRepository departmentRepository,
                          DesignationRepository designationRepository,
                          EmployeeEventRepository eventRepository,
                          EssLeavePort essLeavePort) {
        this(employeeRepository, departmentRepository, designationRepository,
                eventRepository, essLeavePort, null);
    }

    EmployeeDetailSupport(EmployeeRepository employeeRepository,
                          DepartmentRepository departmentRepository,
                          DesignationRepository designationRepository,
                          EmployeeEventRepository eventRepository,
                          EssLeavePort essLeavePort,
                          CustomFieldService customFieldService) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.eventRepository = eventRepository;
        this.essLeavePort = essLeavePort;
        this.customFieldService = customFieldService;
    }

    /** Directory listing: query normalization, the paged repository read, and DTO assembly. */
    EmployeeListResponse listEmployees(String tenantId, EmployeeActorContext ctx, EmployeeListQuery query) {
        EmployeeListQuery q = query == null
                ? new EmployeeListQuery(null, null, null, null, null, null, null, null)
                : query;

        int page = q.page() == null || q.page() < 1 ? 1 : q.page();
        int pageSize = q.pageSize() == null || q.pageSize() < 1 ? 15 : Math.min(q.pageSize(), 100);
        String status = EmployeeMappingSupport.blankToNull(q.status());
        if (status != null && !"ALL".equals(status)) {
            EmployeeCreateSupport.requireStatus(status);
        } else {
            status = null;
        }
        String employmentType = EmployeeMappingSupport.blankToNull(q.employmentType());
        if (employmentType != null) {
            EmployeeCreateSupport.requireEmploymentType(employmentType);
        }
        boolean descending = "desc".equalsIgnoreCase(EmployeeMappingSupport.blankToNull(q.direction()));
        Sort.Direction dir = descending ? Sort.Direction.DESC : Sort.Direction.ASC;
        Sort sort = switch (q.sort() == null ? "" : q.sort().trim()) {
            case "code" -> Sort.by(dir, "employeeCode");
            case "joining" -> Sort.by(dir, "joiningDate").and(Sort.by(Sort.Direction.ASC, "employeeCode"));
            default -> Sort.by(dir, "firstName").and(Sort.by(dir, "lastName"));
        };

        Page<Employee> result = employeeRepository.findDirectory(
                tenantId,
                EmployeeMappingSupport.blankToNull(q.search()),
                EmployeeMappingSupport.blankToNull(q.departmentId()),
                status,
                employmentType,
                PageRequest.of(page - 1, pageSize, sort));
        List<Employee> rows = result == null || result.getContent() == null ? List.of() : result.getContent();
        long total = result == null ? 0 : result.getTotalElements();

        Map<String, String> deptNames = departmentNames(tenantId);
        Map<String, String> desigTitles = designationTitles(tenantId);
        Map<String, String> managerNames = new HashMap<>();
        boolean withSalary = EmployeeMappingSupport.hasSalaryPermission(ctx);
        List<EmployeeDTO> dtos = new ArrayList<>(rows.size());
        for (Employee e : rows) {
            dtos.add(toDTO(e, tenantId, withSalary, deptNames, desigTitles, managerNames, null));
        }
        return new EmployeeListResponse(dtos, total, page, pageSize);
    }

    /**
     * Detail assembly for an already-required employee: department /
     * designation / manager refs, capped salary-gated events, the
     * leave-balance section, and (when wired) the custom-fields section.
     * The facade keeps the tenant, salary and self gates that feed
     * {@code withSalary} / {@code canSeeSalaryEvents}; the same
     * {@code withSalary} boolean drives custom-field masking.
     */
    EmployeeDetailResponse detail(String tenantId, boolean withSalary, Employee employee,
                                  String id, boolean canSeeSalaryEvents, EmployeeActorContext ctx,
                                  EmployeeSalaryHistoryPort salaryHistoryPort,
                                  EmployeeDocumentHistoryPort documentHistoryPort) {
        Department department = employee.getDepartmentId() == null ? null
                : departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(employee.getDepartmentId(), tenantId).orElse(null);
        Designation designation = employee.getDesignationId() == null ? null
                : designationRepository.findByIdAndTenantIdAndDeletedAtIsNull(employee.getDesignationId(), tenantId).orElse(null);
        Employee manager = employee.getManagerId() == null ? null
                : employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(employee.getManagerId(), tenantId).orElse(null);

        List<EmployeeEvent> eventRows = eventRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(tenantId, id);
        List<EmployeeEventDTO> events = events(eventRows, canSeeSalaryEvents);

        return new EmployeeDetailResponse(
                toDTO(employee, tenantId, withSalary, departmentNames(tenantId), designationTitles(tenantId), new HashMap<>(), null),
                department == null ? null : new EmployeeDepartmentRefDTO(department.getId(), department.getName()),
                designation == null ? null : new EmployeeDesignationRefDTO(designation.getId(), designation.getTitle()),
                manager == null ? null : new EmployeeManagerRefDTO(manager.getId(), EmployeeMappingSupport.fullName(manager), manager.getEmployeeCode()),
                salaryStructures(tenantId, employee, withSalary, salaryHistoryPort),
                events,
                documents(tenantId, employee, id, ctx, documentHistoryPort),
                leaveBalances(tenantId, id),
                customFields(tenantId, id, withSalary));
    }

    /**
     * Payroll-owned salary history (salary-permitted callers only). Uses the
     * optional foundation port; absent port/failure yields an empty list —
     * never fabricated rows.
     */
    private static List<EmployeeSalaryStructureDTO> salaryStructures(
            String tenantId, Employee employee, boolean withSalary,
            EmployeeSalaryHistoryPort salaryHistoryPort) {
        if (!withSalary || salaryHistoryPort == null || employee == null) {
            return List.of();
        }
        String employeeName = EmployeeMappingSupport.fullName(employee);
        try {
            List<EmployeeSalaryHistoryPort.SalaryStructureFact> facts =
                    salaryHistoryPort.salaryStructures(tenantId, employee.getId());
            if (facts == null || facts.isEmpty()) {
                return List.of();
            }
            List<EmployeeSalaryStructureDTO> rows = new ArrayList<>(facts.size());
            for (EmployeeSalaryHistoryPort.SalaryStructureFact fact : facts) {
                if (fact == null) {
                    continue;
                }
                rows.add(new EmployeeSalaryStructureDTO(
                        fact.id(),
                        fact.employeeId(),
                        employeeName,
                        fact.basicMonthly(),
                        fact.hraMonthly(),
                        fact.otherAllowancesMonthly(),
                        fact.variablePayMonthly(),
                        fact.effectiveFrom(),
                        fact.note(),
                        fact.createdAt()));
            }
            return rows;
        } catch (RuntimeException ex) {
            return List.of();
        }
    }

    /**
     * Documents-owned employee documents after the documents module's own
     * visibility filtering. Uses the optional foundation port; absent port or
     * failure yields an empty list — never fabricated rows.
     */
    private static List<EmployeeDocumentDTO> documents(
            String tenantId, Employee employee, String employeeId, EmployeeActorContext ctx,
            EmployeeDocumentHistoryPort documentHistoryPort) {
        if (documentHistoryPort == null || ctx == null) {
            return List.of();
        }
        try {
            List<EmployeeDocumentHistoryPort.DocumentFact> facts = documentHistoryPort
                    .documentsForEmployee(tenantId, employeeId, ctx.employeeId(), ctx.permissions());
            if (facts == null || facts.isEmpty()) {
                return List.of();
            }
            String fallbackName = EmployeeMappingSupport.fullName(employee);
            List<EmployeeDocumentDTO> rows = new ArrayList<>(facts.size());
            for (EmployeeDocumentHistoryPort.DocumentFact fact : facts) {
                if (fact == null) {
                    continue;
                }
                rows.add(new EmployeeDocumentDTO(
                        fact.id(),
                        fact.name(),
                        fact.category(),
                        fact.employeeId(),
                        fact.employeeName() == null || fact.employeeName().isBlank()
                                ? fallbackName : fact.employeeName(),
                        fact.sizeBytes(),
                        fact.mimeType(),
                        fact.visibility(),
                        fact.expiresAt(),
                        fact.uploadedBy(),
                        fact.createdAt()));
            }
            return rows;
        } catch (RuntimeException ex) {
            return List.of();
        }
    }

    /**
     * Custom fields for the detail page, through the custom-field service's
     * detail read (employee already resolved in-tenant by the facade; the
     * {@code withSalary} gate computed for this detail read drives masking).
     * Unwired (legacy constructions) yields null — see
     * {@link EmployeeDetailResponse}. Failures propagate like the other
     * same-module detail reads (undecryptable values already degrade to
     * masked null inside the service, so they never fail the page here).
     */
    List<CustomFieldValueDTO> customFields(String tenantId, String employeeId, boolean withSalary) {
        if (customFieldService == null) {
            return null;
        }
        return customFieldService.valuesForDetail(tenantId, employeeId, withSalary);
    }

    /** Cheap searchable picker rows (salary-free, not page-capped at 100). */
    EmployeeOptionsResponse options(String tenantId, EmployeeOptionsQuery query) {
        String status = query == null ? null : EmployeeMappingSupport.blankToNull(query.status());
        if (status != null && !Set.of("ACTIVE", "PROBATION", "NOTICE_PERIOD").contains(status)) {
            throw new BusinessException("Invalid employee status filter for options.");
        }
        int limit = query == null || query.limit() == null ? 50 : Math.max(1, Math.min(query.limit(), 500));
        String search = query == null ? null : EmployeeMappingSupport.blankToNull(query.search());
        List<Employee> rows = employeeRepository.findEmployeeOptions(tenantId, search, status, PageRequest.of(0, limit));
        List<EmployeeOptionDTO> options = new ArrayList<>();
        if (rows != null) {
            for (Employee e : rows) {
                options.add(new EmployeeOptionDTO(e.getId(), e.getFirstName(), e.getLastName(),
                        e.getEmployeeCode(), e.getEmploymentStatus(), EmployeeMappingSupport.fullName(e)));
            }
        }
        return new EmployeeOptionsResponse(options);
    }

    EmployeeDTO toDTO(Employee e, String tenantId, boolean withSalary,
                      Map<String, String> deptNames, Map<String, String> desigTitles,
                      Map<String, String> managerNames, Boolean hasLogin) {
        return EmployeeMappingSupport.toDTO(e, withSalary,
                e.getDepartmentId() == null ? null : deptNames.get(e.getDepartmentId()),
                e.getDesignationId() == null ? null : desigTitles.get(e.getDesignationId()),
                managerName(tenantId, e.getManagerId(), managerNames),
                hasLogin);
    }

    /**
     * Detail events, newest first as returned by the repository, capped at
     * {@link #MAX_EVENT_ROWS}; SALARY_REVISION rows (which embed amounts)
     * are salary-gated like TS.
     */
    List<EmployeeEventDTO> events(List<EmployeeEvent> eventRows, boolean canSeeSalaryEvents) {
        List<EmployeeEventDTO> events = new ArrayList<>();
        if (eventRows != null) {
            for (EmployeeEvent event : eventRows) {
                if (events.size() >= MAX_EVENT_ROWS) {
                    break;
                }
                if (!canSeeSalaryEvents && "SALARY_REVISION".equals(event.getType())) {
                    continue;
                }
                events.add(new EmployeeEventDTO(event.getId(), event.getType(), event.getDetail(),
                        event.getActorEmail(), event.getCreatedAt() == null ? null : event.getCreatedAt().toString()));
            }
        }
        return events;
    }

    /**
     * Leave balances for the detail page, through the leave module's foundation
     * port (employees may not import leave). A missing port or a failing leave
     * read yields an empty section rather than failing the whole detail read.
     */
    List<LeaveBalanceDTO> leaveBalances(String tenantId, String employeeId) {
        if (essLeavePort == null) {
            return List.of();
        }
        try {
            List<EssLeaveBalanceData> rows = essLeavePort.getLeaveBalances(tenantId, employeeId, null);
            if (rows == null || rows.isEmpty()) {
                return List.of();
            }
            List<LeaveBalanceDTO> balances = new ArrayList<>(rows.size());
            for (EssLeaveBalanceData row : rows) {
                if (row == null) {
                    continue;
                }
                balances.add(new LeaveBalanceDTO(row.leaveTypeId(), row.leaveTypeName(), row.colorKey(),
                        row.year(), row.entitled(), row.used(), row.pending(), row.carriedForward(),
                        row.available()));
            }
            return balances;
        } catch (RuntimeException ignored) {
            // Detail read stays available even if the leave source is down.
            return List.of();
        }
    }

    String managerName(String tenantId, String managerId, Map<String, String> cache) {
        if (managerId == null) {
            return null;
        }
        if (cache.containsKey(managerId)) {
            return cache.get(managerId);
        }
        String name = employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(managerId, tenantId)
                .map(EmployeeMappingSupport::fullName).orElse(null);
        cache.put(managerId, name);
        return name;
    }

    String employeeName(String tenantId, String employeeId) {
        if (employeeId == null) {
            return "-";
        }
        return employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(employeeId, tenantId)
                .map(EmployeeMappingSupport::fullName).orElse("-");
    }

    String departmentName(String tenantId, String departmentId) {
        if (departmentId == null) {
            return "-";
        }
        return departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(departmentId, tenantId)
                .map(Department::getName).orElse("-");
    }

    String designationTitle(String tenantId, String designationId) {
        if (designationId == null) {
            return null;
        }
        return designationRepository.findByIdAndTenantIdAndDeletedAtIsNull(designationId, tenantId)
                .map(Designation::getTitle).orElse(null);
    }

    Map<String, String> departmentNames(String tenantId) {
        Map<String, String> names = new HashMap<>();
        List<Department> departments = departmentRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId);
        if (departments != null) {
            for (Department d : departments) {
                if (d.getId() != null) {
                    names.put(d.getId(), d.getName());
                }
            }
        }
        return names;
    }

    Map<String, String> designationTitles(String tenantId) {
        Map<String, String> titles = new HashMap<>();
        List<Designation> designations = designationRepository.findByTenantIdAndDeletedAtIsNullOrderByTitleAsc(tenantId);
        if (designations != null) {
            for (Designation d : designations) {
                if (d.getId() != null) {
                    titles.put(d.getId(), d.getTitle());
                }
            }
        }
        return titles;
    }
}
