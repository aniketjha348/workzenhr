package com.workzenhr.modules.attendance.application;

import java.time.LocalDate;

/**
 * One employee × day cell of the roster board.
 *
 * <p>{@code state} mirrors the ESS schedule states: {@code SHIFT} (a shift
 * applies from an assignment or the tenant default), {@code WEEKLY_OFF},
 * {@code HOLIDAY} or {@code UNASSIGNED} (no assignment and no default shift;
 * the static fallback is never shown as a schedule). {@code source} is the
 * resolver label (EMPLOYEE_ASSIGNMENT, DEPARTMENT_ASSIGNMENT, …,
 * LEGACY_SHIFT_ID, DEFAULT_SHIFT, FALLBACK_SHIFT) and {@code assignmentId} the
 * winning assignment row when the source is an assignment tier.
 */
public record ShiftRosterCellDTO(
        LocalDate date,
        String state,
        String shiftId,
        String shiftName,
        String startTime,
        String endTime,
        boolean overnight,
        String holidayName,
        String source,
        String assignmentId) {
}
