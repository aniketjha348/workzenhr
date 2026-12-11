package com.workzenhr.modules.attendance.application;

import java.util.List;

/** Roster block of GET /attendance/shifts: {@code { rows, total }}. */
public record ShiftRoster(List<RosterEmployeeDTO> rows, Long total) {
}
