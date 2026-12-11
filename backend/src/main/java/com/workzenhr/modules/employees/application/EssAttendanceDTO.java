package com.workzenhr.modules.employees.application;

/** Employees-local summary of the attendance-owned AttendanceRecordDTO (today only). */
public record EssAttendanceDTO(
        String id,
        String employeeId,
        String employeeName,
        String employeeCode,
        String date,
        String checkIn,
        String checkOut,
        Integer workedMinutes,
        String status,
        Integer lateMinutes,
        Integer overtimeMinutes,
        String correctionStatus,
        String source) {
}
