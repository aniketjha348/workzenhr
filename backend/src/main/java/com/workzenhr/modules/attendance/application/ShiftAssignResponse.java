package com.workzenhr.modules.attendance.application;

/** POST /attendance/shifts/assign payload: {@code { assignment }}. */
public record ShiftAssignResponse(ShiftAssignmentDTO assignment) {
}
