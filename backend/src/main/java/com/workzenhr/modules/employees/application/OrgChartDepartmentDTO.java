package com.workzenhr.modules.employees.application;

/**
 * Org-chart department entry: {@code { id, name, headEmployeeId }} + V15
 * {@code parentId} (null = root) so the UI can nest departments.
 */
public record OrgChartDepartmentDTO(
        String id,
        String name,
        String headEmployeeId,
        String parentId) {
}
