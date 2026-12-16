package com.workzenhr.modules.attendance.application;

/**
 * Legacy single-assignment result (POST /attendance/shifts/assign): the
 * employees-owned {@code Employee.shiftId} write. Employee name/code are
 * employees-module joins (deferred): null until that read model is wired.
 * Effective-dated assignments live in {@link EffectiveShiftAssignmentDTO}.
 */
public record ShiftAssignmentDTO(
        String employeeId,
        String employeeName,
        String employeeCode,
        String shiftId,
        String shiftName) {
}
