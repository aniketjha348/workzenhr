package com.workzenhr.modules.employees.application;

/** Mirror of TS {@code TeamDTO} (employees/types.ts). */
public record TeamDTO(
        String id,
        String name,
        String description,
        String departmentId,
        String departmentName,
        String leadEmployeeId,
        String leadName) {
}
