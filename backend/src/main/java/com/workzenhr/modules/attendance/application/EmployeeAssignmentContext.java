package com.workzenhr.modules.attendance.application;

import java.util.List;

/**
 * Primitive org dimensions of one employee for shift resolution, kept as plain
 * ids/strings because the employees module owns those facts and attendance
 * must not import it (ArchUnit). {@code departmentId}/{@code locationId}/
 * {@code designationId} are single-valued, {@code teamIds} is the employee's
 * team memberships (empty when unknown — Employee has no team link in-model
 * today), and {@code legacyShiftId} is the current single
 * {@code Employee.shiftId} when the caller can supply it. Any dimension may
 * be null/blank: its tier is then skipped, never guessed.
 */
public record EmployeeAssignmentContext(
        String employeeId,
        String departmentId,
        List<String> teamIds,
        String locationId,
        String designationId,
        String legacyShiftId) {

    public EmployeeAssignmentContext {
        teamIds = teamIds == null ? List.of() : List.copyOf(teamIds);
    }

    /** Employee-only context (the punch path, where org dimensions are not readable). */
    public static EmployeeAssignmentContext forEmployee(String employeeId) {
        return new EmployeeAssignmentContext(employeeId, null, List.of(), null, null, null);
    }
}
