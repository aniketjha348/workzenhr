package com.workzenhr.modules.attendance.application;

import java.util.List;

/**
 * One employee row of the roster board: display facts plus one resolved cell
 * per day of the requested window (same order as
 * {@link ShiftRosterBoardResponse#days()}).
 */
public record ShiftRosterBoardEmployee(
        String employeeId,
        String name,
        String employeeCode,
        String departmentName,
        List<ShiftRosterCellDTO> days) {
}
