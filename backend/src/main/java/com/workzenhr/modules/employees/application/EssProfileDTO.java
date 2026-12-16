package com.workzenhr.modules.employees.application;

/** ESS profile summary (designation/department are display names, or null). */
public record EssProfileDTO(
        String employeeId,
        String name,
        String employeeCode,
        String designation,
        String department,
        String joiningDate) {
}
