package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.Size;

/**
 * Mirror of {@code OrganizationDepartmentPatchSchema} (all fields optional)
 * + V15 {@code parentId}. Null means no change (Java record limitation);
 * pass an empty string to move the department to the root.
 */
public record DepartmentPatchRequest(
        @Size(max = 80) String name,
        @Size(max = 400) String description,
        @Size(max = 64) String headEmployeeId,
        @Size(max = 120) String location,
        @Size(max = 64) String parentId) {
}
