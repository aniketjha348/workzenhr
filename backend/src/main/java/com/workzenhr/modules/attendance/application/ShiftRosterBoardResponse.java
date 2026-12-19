package com.workzenhr.modules.attendance.application;

import java.time.LocalDate;
import java.util.List;

/**
 * Weekly/monthly roster board payload (GET
 * /attendance/shifts/assignments/roster). {@code total} is the full live
 * employee count while {@code employees} is capped (200) like the shifts
 * roster block; {@code timezone} is the tenant IANA zone used to compute
 * {@code today}.
 */
public record ShiftRosterBoardResponse(
        LocalDate from,
        LocalDate to,
        String timezone,
        LocalDate today,
        List<ShiftRosterBoardDay> days,
        List<ShiftRosterBoardEmployee> employees,
        long total) {
}
