package com.workzenhr.modules.attendance.application;

/**
 * Resolution preview: the shift that would apply plus its source label
 * (EMPLOYEE_ASSIGNMENT / DEPARTMENT_ASSIGNMENT / TEAM_ASSIGNMENT /
 * LOCATION_ASSIGNMENT / DESIGNATION_ASSIGNMENT / LEGACY_SHIFT_ID /
 * DEFAULT_SHIFT / FALLBACK_SHIFT) and the winning assignment id when any.
 */
public record ShiftResolutionDTO(ShiftDTO shift, String source, String assignmentId) {
}
