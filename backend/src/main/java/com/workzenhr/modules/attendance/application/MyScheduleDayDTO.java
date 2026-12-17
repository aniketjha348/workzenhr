package com.workzenhr.modules.attendance.application;

import java.time.LocalDate;

/**
 * One day of the employee's own shift schedule.
 *
 * <p>{@code state} is one of:
 * <ul>
 *   <li>{@code SHIFT} — a shift applies (assigned via employee/group/legacy
 *       tier or the tenant's configured default shift). {@code shift} carries
 *       its details; {@code shiftChanged} is true when the last scheduled
 *       workday before this one used a different shift.</li>
 *   <li>{@code WEEKLY_OFF} — the shift's (or tenant's) weekly-off days include
 *       this weekday. {@code shift} is null.</li>
 *   <li>{@code HOLIDAY} — a tenant holiday falls on this date;
 *       {@code holidayName} carries its name. {@code shift} is null.</li>
 *   <li>{@code UNASSIGNED} — no shift assignment applies and the tenant has no
 *       default shift (the static fallback shift is never shown as a
 *       schedule). {@code shift} is null.</li>
 * </ul>
 * {@code source} is the resolver source label for the date (e.g.
 * EMPLOYEE_ASSIGNMENT, DEPARTMENT_ASSIGNMENT, DEFAULT_SHIFT, FALLBACK_SHIFT)
 * so callers can tell a configured default from an unassigned day.
 */
public record MyScheduleDayDTO(
        LocalDate date,
        String dayOfWeek,
        String state,
        MyScheduleShiftDTO shift,
        String holidayName,
        String source,
        boolean shiftChanged) {
}
