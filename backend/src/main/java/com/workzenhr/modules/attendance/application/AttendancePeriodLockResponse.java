package com.workzenhr.modules.attendance.application;

import java.time.LocalDate;
import java.util.List;

/**
 * Finalized payroll periods overlapping the requested window. Empty means no
 * locking run exists (edits are not blocked by payroll). The UI shows the
 * banner and blocks post-lock corrections with the run status as reason.
 */
public record AttendancePeriodLockResponse(
        LocalDate from,
        LocalDate to,
        List<AttendancePeriodLockDTO> locks) {
}
