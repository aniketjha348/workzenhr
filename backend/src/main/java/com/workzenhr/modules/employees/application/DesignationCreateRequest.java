package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Mirror of {@code OrganizationDesignationCreateSchema} + V15 {@code gradeId}. */
public record DesignationCreateRequest(
        @NotBlank @Size(max = 80) String title,
        @Size(max = 30) String level,
        @Size(max = 64) String departmentId,
        @Size(max = 64) String gradeId) {
}
