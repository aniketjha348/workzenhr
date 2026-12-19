package com.workzenhr.modules.leave.application;

import java.util.List;

/**
 * Team staffing context for a previewed range: colleagues of the target
 * employee's <em>department</em> whose APPROVED leave overlaps the dates
 * (the target employee is excluded).
 *
 * <p>{@code onLeaveCount} counts the overlapping approved requests;
 * {@code names} lists the resolved display names of the employees behind
 * them (an unresolved name is simply omitted, so the list can be shorter
 * than the count).
 *
 * <p>Empty when the department is unknown (facts read-model absent) - the
 * preview never guesses a team from nothing.
 */
public record LeavePreviewStaffingDTO(int onLeaveCount, List<String> names) {
}
