package com.workzenhr.modules.employees.application;

/**
 * Mirror of {@code EmployeeListQuerySchema} (GET /employees).
 * status: ALL | PROBATION | ACTIVE | NOTICE_PERIOD | EXITED (ALL = no filter,
 * EXITED included by default). sort: name | code | joining.
 */
public record EmployeeListQuery(
        String search,
        String departmentId,
        String status,
        String employmentType,
        String sort,
        String direction,
        Integer page,
        Integer pageSize) {
}
