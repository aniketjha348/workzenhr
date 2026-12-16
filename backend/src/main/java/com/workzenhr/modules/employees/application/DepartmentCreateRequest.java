package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Mirror of {@code OrganizationDepartmentCreateSchema} + V15 {@code parentId}. */
public record DepartmentCreateRequest(
        @NotBlank @Size(max = 80) String name,
        @Size(max = 400) String description,
        @Size(max = 64) String headEmployeeId,
        @Size(max = 120) String location,
        @Size(max = 64) String parentId) {
}
