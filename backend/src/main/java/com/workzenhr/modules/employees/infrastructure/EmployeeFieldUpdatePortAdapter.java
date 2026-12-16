package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.EmployeeEvent;
import com.workzenhr.modules.employees.domain.EmployeeHistory;
import com.workzenhr.platform.tenant.EmployeeFieldUpdatePort;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Employees-owned adapter for {@link EmployeeFieldUpdatePort}: applies one
 * org-assignment field update from a workflow rule.
 *
 * <p><b>Path chosen: repository-direct, mirroring {@code patchEmployee} —
 * NOT via {@code EmployeeServiceImpl.patchEmployee}.</b> Inspection of
 * {@code patchEmployee} shows its salary/bank/status guards (self-service
 * bans, {@code employees:read_salary}, the OWNER-exit guard and the
 * login-rank guard) never fire for department/designation/manager/location
 * updates, so a service call <em>would</em> work — but only with a
 * fabricated {@code EmployeeActorContext}. The one honest construction
 * site, {@code EmployeeActorContextResolver}, builds that context from a
 * real authenticated session (tenant, role, user/employee ids,
 * permissions); a workflow firing has no session and no login, so reaching
 * the service would mean inventing an OWNER-equivalent principal that does
 * not exist as a {@code TenantUser} and stamping its invented email onto
 * history/event audit rows. That is faking an actor, and it is also
 * brittle: any future patch-side gate would silently apply to (or be
 * bypassed by) the invented context. The established precedent in this
 * module is the opposite choice — {@link CandidateHireAdapter} and
 * {@link PreboardingHireAdapter} bypass the create service for exactly
 * this reason ("requires an EmployeeActorContext that the flow does not
 * have") and mirror the service's field rules locally;
 * {@link ProbationDirectoryAdapter} is the write-port precedent
 * (repository write + audit row in the caller's transaction, no actor
 * context).
 *
 * <p><b>What is mirrored from {@code patchEmployee} for these four
 * fields</b> (its guards live in package-private helpers —
 * {@code EmployeeReferenceSupport} / {@code EmployeeHistoryCapture} — so
 * they are replicated here, same-as {@link CandidateHireAdapter}
 * duplicating the code-format helper):
 * <ul>
 *   <li>tenant-scoped live employee required;</li>
 *   <li>department/designation/location must exist live in the tenant;</li>
 *   <li>manager must exist live in the tenant, must not be the employee
 *       themself, and must not create a reporting cycle (same upward walk);</li>
 *   <li>{@code updatedAt} stamped on save;</li>
 *   <li>one effective-dated {@code employee_history} row per real change
 *       (raw old/new values, field name as stored by patch,
 *       {@code effectiveFrom} = today UTC);</li>
 *   <li>a {@code PROMOTION} employee event for department/designation/
 *       manager moves with patch's exact detail wording and name fallbacks
 *       ("-" for missing department/manager names, null title for
 *       designation) — and, as in patch, NO event for location-only moves;</li>
 *   <li>writing the already-current value is a successful no-op with no
 *       history/event rows.</li>
 * </ul>
 *
 * <p><b>Deliberate deviation:</b> patch treats a blank string as
 * clear-to-null for these fields; this port rejects blank values outright
 * (see the port contract). A workflow {@code ${field}} substitution that
 * resolves blank means "payload field absent", and must never silently
 * clear an org assignment. Clearing is a follow-up, not a silent default.
 *
 * <p><b>Actor:</b> the engine passes a null {@code actorEmail} (system
 * firing). History {@code changed_by} and the event actor then record
 * {@link #SYSTEM_ACTOR} — an explicit system marker, not an invented
 * person. A caller that does have a real actor email gets it recorded
 * verbatim (trimmed).
 *
 * <p>Validation failures return {@link EmployeeFieldUpdatePort.UpdateResult#failed}
 * with payload-free reasons (no submitted ids in the detail); repository
 * exceptions propagate to the engine's per-action isolation. The adapter
 * runs in the caller's transaction (class-level {@code @Transactional}
 * joins the worker drain batch), so the employee change, history/event
 * rows and the execution audit row commit or retry together.
 */
@Component
@Transactional
public class EmployeeFieldUpdatePortAdapter implements EmployeeFieldUpdatePort {

    /** Recorded as changed_by/event actor for system-initiated (null-actor) updates. */
    static final String SYSTEM_ACTOR = "workflow-engine";

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final OfficeLocationRepository officeLocationRepository;
    private final EmployeeHistoryRepository historyRepository;
    private final EmployeeEventRepository eventRepository;

    @Autowired
    public EmployeeFieldUpdatePortAdapter(EmployeeRepository employeeRepository,
                                          DepartmentRepository departmentRepository,
                                          DesignationRepository designationRepository,
                                          OfficeLocationRepository officeLocationRepository,
                                          EmployeeHistoryRepository historyRepository,
                                          EmployeeEventRepository eventRepository) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.officeLocationRepository = officeLocationRepository;
        this.historyRepository = historyRepository;
        this.eventRepository = eventRepository;
    }

    @Override
    public UpdateResult updateField(String tenantId, String employeeId, String field,
                                    String value, String actorEmail) {
        String tenant = blankToNull(tenantId);
        String employeeRef = blankToNull(employeeId);
        if (tenant == null || employeeRef == null) {
            return UpdateResult.failed("tenantId and employeeId are required");
        }
        String targetField = blankToNull(field);
        if (targetField == null || !ALLOWED_FIELDS.contains(targetField)) {
            return UpdateResult.failed("field is not an allowed FIELD_UPDATE field");
        }
        String newValue = blankToNull(value);
        if (newValue == null) {
            return UpdateResult.failed("value is required (clearing a field is not supported)");
        }

        Employee employee = employeeRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(employeeRef, tenant)
                .orElse(null);
        if (employee == null || !tenant.equals(employee.getTenantId())) {
            return UpdateResult.failed("employee not found");
        }

        String oldValue = currentValue(employee, targetField);
        if (Objects.equals(oldValue, newValue)) {
            // Already-current value: patch writes no history/event for an
            // unchanged field; mirror that as a successful no-op.
            return UpdateResult.ok();
        }

        UpdateResult referenceFailure = checkReference(tenant, employee, targetField, newValue);
        if (referenceFailure != null) {
            return referenceFailure;
        }

        String actor = actorEmail == null || actorEmail.isBlank()
                ? SYSTEM_ACTOR : actorEmail.trim();
        // Event wording uses the same name fallbacks as the patch path;
        // resolve before mutating (reference rows are unaffected by the
        // employee save, so either order sees the same names).
        String eventDetail = switch (targetField) {
            case "departmentId" -> "Department " + departmentName(tenant, oldValue)
                    + " -> " + departmentName(tenant, newValue);
            case "designationId" -> "Designation " + designationTitle(tenant, oldValue)
                    + " -> " + designationTitle(tenant, newValue);
            case "managerId" -> "Manager " + employeeName(tenant, oldValue)
                    + " -> " + employeeName(tenant, newValue);
            default -> null; // locationId: patch writes no event for location moves
        };

        applyField(employee, targetField, newValue);
        employee.setUpdatedAt(Instant.now());
        employeeRepository.save(employee);

        if (eventDetail != null) {
            EmployeeEvent event = new EmployeeEvent();
            event.setTenantId(tenant);
            event.setEmployeeId(employee.getId());
            event.setType("PROMOTION");
            event.setDetail(eventDetail);
            event.setActorEmail(actor);
            event.setCreatedAt(Instant.now());
            eventRepository.save(event);
        }

        // Effective-dated history row, mirroring EmployeeHistoryCapture.toRow
        // (package-private to the application package; replicated here).
        EmployeeHistory row = new EmployeeHistory();
        row.setTenantId(tenant);
        row.setEmployeeId(employee.getId());
        row.setFieldName(targetField);
        row.setOldValue(oldValue);
        row.setNewValue(newValue);
        row.setEffectiveFrom(LocalDate.now(ZoneOffset.UTC));
        row.setChangedBy(actor);
        row.setCreatedAt(Instant.now());
        historyRepository.save(row);

        return UpdateResult.ok();
    }

    // ------------------------------------------------------------ reference checks

    /** Null when the proposed value passes patch's reference rules for the field. */
    private UpdateResult checkReference(String tenantId, Employee employee,
                                        String field, String newValue) {
        return switch (field) {
            case "departmentId" -> departmentRepository
                    .findByIdAndTenantIdAndDeletedAtIsNull(newValue, tenantId).isEmpty()
                    ? UpdateResult.failed("department not found") : null;
            case "designationId" -> designationRepository
                    .findByIdAndTenantIdAndDeletedAtIsNull(newValue, tenantId).isEmpty()
                    ? UpdateResult.failed("designation not found") : null;
            case "locationId" -> officeLocationRepository
                    .findByIdAndTenantIdAndDeletedAtIsNull(newValue, tenantId).isEmpty()
                    ? UpdateResult.failed("location not found") : null;
            case "managerId" -> checkManager(tenantId, employee, newValue);
            default -> UpdateResult.failed("field is not an allowed FIELD_UPDATE field");
        };
    }

    /** Patch parity: manager exists (live, same tenant), is not self, creates no cycle. */
    private UpdateResult checkManager(String tenantId, Employee employee, String newManagerId) {
        if (newManagerId.equals(employee.getId())) {
            return UpdateResult.failed("An employee cannot report to themself.");
        }
        if (employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(newManagerId, tenantId).isEmpty()) {
            return UpdateResult.failed("manager not found");
        }
        List<Employee> all = employeeRepository
                .findByTenantIdAndDeletedAtIsNullOrderByFirstNameAscLastNameAsc(tenantId);
        Map<String, String> managerOf = new HashMap<>();
        if (all != null) {
            for (Employee e : all) {
                if (e != null && e.getId() != null) {
                    managerOf.put(e.getId(), e.getManagerId());
                }
            }
        }
        Set<String> seen = new HashSet<>();
        String cursor = newManagerId;
        while (cursor != null && seen.add(cursor)) {
            if (cursor.equals(employee.getId())) {
                return UpdateResult.failed("This manager would create a circular reporting line.");
            }
            cursor = managerOf.get(cursor);
        }
        return null;
    }

    // ------------------------------------------------------------ field access / names

    private static String currentValue(Employee employee, String field) {
        return switch (field) {
            case "departmentId" -> employee.getDepartmentId();
            case "designationId" -> employee.getDesignationId();
            case "managerId" -> employee.getManagerId();
            case "locationId" -> employee.getLocationId();
            default -> null;
        };
    }

    private static void applyField(Employee employee, String field, String newValue) {
        switch (field) {
            case "departmentId" -> employee.setDepartmentId(newValue);
            case "designationId" -> employee.setDesignationId(newValue);
            case "managerId" -> employee.setManagerId(newValue);
            case "locationId" -> employee.setLocationId(newValue);
            default -> throw new IllegalStateException("unreachable: field allowlisted above");
        }
    }

    // Name fallbacks mirror EmployeeDetailSupport exactly (patch event wording).

    private String departmentName(String tenantId, String departmentId) {
        if (departmentId == null) {
            return "-";
        }
        return departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(departmentId, tenantId)
                .map(Department::getName).orElse("-");
    }

    private String designationTitle(String tenantId, String designationId) {
        if (designationId == null) {
            return null;
        }
        return designationRepository.findByIdAndTenantIdAndDeletedAtIsNull(designationId, tenantId)
                .map(Designation::getTitle).orElse(null);
    }

    private String employeeName(String tenantId, String employeeId) {
        if (employeeId == null) {
            return "-";
        }
        return employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(employeeId, tenantId)
                .map(EmployeeFieldUpdatePortAdapter::fullName).orElse("-");
    }

    private static String fullName(Employee e) {
        String first = e.getFirstName() == null ? "" : e.getFirstName().trim();
        String last = e.getLastName() == null ? "" : e.getLastName().trim();
        return (first + " " + last).trim();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
