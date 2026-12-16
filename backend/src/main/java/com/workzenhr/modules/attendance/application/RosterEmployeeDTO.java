package com.workzenhr.modules.attendance.application;

/**
 * Mirrors TS {@code RosterRow} (attendance-shifts-shared.ts), nested inside
 * the GET /attendance/shifts payload. departmentName/shiftId/shiftName null
 * when the employee follows the default shift.
 */
public record RosterEmployeeDTO(
        String employeeId,
        String name,
        String employeeCode,
        String departmentName,
        String shiftId,
        String shiftName) {
}
