package com.workzenhr.modules.employees.application;

/**
 * Mirror of {@code EmployeeOptionsQuerySchema} (GET /employees/options).
 * status: ACTIVE | PROBATION | NOTICE_PERIOD; limit defaults to 50 (max 500).
 */
public record EmployeeOptionsQuery(
        String search,
        String status,
        Integer limit) {
}
