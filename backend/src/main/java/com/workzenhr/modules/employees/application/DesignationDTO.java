package com.workzenhr.modules.employees.application;

/**
 * Mirror of TS {@code DesignationDTO} (employees/types.ts) + V15 grade link
 * ({@code gradeId} / resolved {@code gradeName}, both null when ungraded).
 */
public record DesignationDTO(
        String id,
        String title,
        String level,
        String departmentId,
        String departmentName,
        Long employeeCount,
        String gradeId,
        String gradeName) {
}
