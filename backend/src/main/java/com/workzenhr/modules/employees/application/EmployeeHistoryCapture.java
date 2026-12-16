package com.workzenhr.modules.employees.application;

import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.EmployeeHistory;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Pure V15 history capture for {@link EmployeeServiceImpl#patchEmployee}:
 * computes the changed tracked fields (department/designation/manager/
 * location/status, raw old/new values) and builds the append-only
 * {@link EmployeeHistory} rows. Persistence stays in the facade, inside
 * the patch transaction, so same-transaction semantics are unchanged.
 * Not a Spring bean: no proxy, no transaction boundary of its own.
 */
final class EmployeeHistoryCapture {

    private EmployeeHistoryCapture() {
    }

    /** Tracked-field values captured from an employee before a patch is applied. */
    record Snapshot(String departmentId, String designationId, String managerId,
                    String locationId, String employmentStatus) {
    }

    /** One changed tracked field: raw old/new values, field name as stored on the row. */
    record FieldChange(String fieldName, String oldValue, String newValue) {
    }

    static Snapshot snapshot(Employee employee) {
        return new Snapshot(employee.getDepartmentId(), employee.getDesignationId(),
                employee.getManagerId(), employee.getLocationId(), employee.getEmploymentStatus());
    }

    /**
     * Changed tracked fields between {@code before} and {@code after}, in the
     * original capture order: departmentId, designationId, managerId,
     * locationId, employmentStatus. Unchanged fields produce no entry.
     */
    static List<FieldChange> changes(Snapshot before, Employee after) {
        List<FieldChange> changes = new ArrayList<>();
        addIfChanged(changes, "departmentId", before.departmentId(), after.getDepartmentId());
        addIfChanged(changes, "designationId", before.designationId(), after.getDesignationId());
        addIfChanged(changes, "managerId", before.managerId(), after.getManagerId());
        addIfChanged(changes, "locationId", before.locationId(), after.getLocationId());
        addIfChanged(changes, "employmentStatus", before.employmentStatus(), after.getEmploymentStatus());
        return changes;
    }

    /** Builds one history row for a changed field (one {@code Instant.now()} per row, as before). */
    static EmployeeHistory toRow(FieldChange change, String tenantId, String employeeId,
                                 LocalDate effectiveFrom, String changedBy) {
        EmployeeHistory row = new EmployeeHistory();
        row.setTenantId(tenantId);
        row.setEmployeeId(employeeId);
        row.setFieldName(change.fieldName());
        row.setOldValue(change.oldValue());
        row.setNewValue(change.newValue());
        row.setEffectiveFrom(effectiveFrom);
        row.setChangedBy(changedBy);
        row.setCreatedAt(Instant.now());
        return row;
    }

    /** History rows to DTOs, newest-first order preserved from the repository. */
    static List<EmployeeHistoryDTO> toDTOs(List<EmployeeHistory> rows) {
        List<EmployeeHistoryDTO> out = new ArrayList<>();
        if (rows != null) {
            for (EmployeeHistory h : rows) {
                out.add(new EmployeeHistoryDTO(h.getId(), h.getEmployeeId(), h.getFieldName(), h.getOldValue(),
                        h.getNewValue(), h.getEffectiveFrom() == null ? null : h.getEffectiveFrom().toString(),
                        h.getChangedBy(), h.getCreatedAt() == null ? null : h.getCreatedAt().toString()));
            }
        }
        return out;
    }

    private static void addIfChanged(List<FieldChange> changes, String fieldName,
                                     String oldValue, String newValue) {
        if (!Objects.equals(oldValue, newValue)) {
            changes.add(new FieldChange(fieldName, oldValue, newValue));
        }
    }
}
