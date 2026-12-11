package com.workzenhr.modules.employees.application;

import java.util.List;

/**
 * Nested department tree node (V15): {@link DepartmentDTO} fields plus the
 * direct {@code children} (empty for leaves). Roots are departments whose
 * {@code parentId} is null or points outside the live tenant set.
 */
public record DepartmentTreeNodeDTO(
        String id,
        String name,
        String description,
        String headEmployeeId,
        String headName,
        String location,
        Long employeeCount,
        String parentId,
        List<DepartmentTreeNodeDTO> children) {

    public DepartmentTreeNodeDTO {
        children = children == null ? List.of() : List.copyOf(children);
    }
}
