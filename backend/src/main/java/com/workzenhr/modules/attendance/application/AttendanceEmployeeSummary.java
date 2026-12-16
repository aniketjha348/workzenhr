package com.workzenhr.modules.attendance.application;

/** One {@code perEmployee} entry of GET /attendance/summary. */
public record AttendanceEmployeeSummary(
        String employeeId,
        String name,
        Integer present,
        Integer late,
        Integer absent,
        Integer onLeave,
        Integer halfDay,
        Integer holiday,
        Integer overtimeMinutes) {
}
