package com.workzenhr.modules.employees.application;

/**
 * Cheap picker row (GET /employees/options) — deliberately salary-free.
 * Mirror of TS {@code EmployeeOptionDTO}.
 */
public record EmployeeOptionDTO(
        String id,
        String firstName,
        String lastName,
        String employeeCode,
        String employmentStatus,
        String name) {
}
