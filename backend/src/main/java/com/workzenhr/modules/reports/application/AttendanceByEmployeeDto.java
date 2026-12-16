package com.workzenhr.modules.reports.application;

/** One employee row of {@code AttendanceReport.byEmployee}. */
public record AttendanceByEmployeeDto(
        String employeeId, String name, long present, long late, long absent, long onLeave, long overtimeMinutes) {
}
