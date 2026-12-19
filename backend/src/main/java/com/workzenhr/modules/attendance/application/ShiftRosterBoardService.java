package com.workzenhr.modules.attendance.application;

import java.time.LocalDate;

/**
 * Whole-org shift roster board (grid of employees × days with resolved
 * shifts, holidays and weekly offs). Read-only; assignment writes stay on
 * {@link ShiftAssignmentService}.
 */
public interface ShiftRosterBoardService {

    /**
     * Resolved board for [from, to]. Both dates may be null (current week in
     * the tenant timezone); the window is capped at 62 days.
     */
    ShiftRosterBoardResponse rosterBoard(ShiftActorContext context, LocalDate from, LocalDate to);
}
