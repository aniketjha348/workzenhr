package com.workzenhr.modules.employees.application;

/**
 * Mirror of TS {@code DepartmentDTO} (employees/types.ts) + V15 hierarchy
 * fields: {@code parentId} (null = root) and its resolved {@code parentName}.
 */
public record DepartmentDTO(
        String id,
        String name,
        String description,
        String headEmployeeId,
        String headName,
        String location,
        Long employeeCount,
        String parentId,
        String parentName) {
}
