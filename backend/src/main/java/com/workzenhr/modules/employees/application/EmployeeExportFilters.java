package com.workzenhr.modules.employees.application;

/** Mirror of TS {@code EmployeeExportFilters} (GET /employees/export). */
public record EmployeeExportFilters(
        String search,
        String departmentId,
        String status,
        String employmentType) {
}
