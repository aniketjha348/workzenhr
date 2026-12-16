package com.workzenhr.modules.employees.application;

/** Mirror of TS {@code EmployeeEventDTO} (employee-detail-types.ts). */
public record EmployeeEventDTO(
        String id,
        String type,
        String detail,
        String actorEmail,
        String createdAt) {
}
