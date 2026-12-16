package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.Size;

/** Mirror of {@code OrganizationDesignationPatchSchema} (all fields optional) + V15 {@code gradeId}. */
public record DesignationPatchRequest(
        @Size(max = 80) String title,
        @Size(max = 30) String level,
        @Size(max = 64) String departmentId,
        @Size(max = 64) String gradeId) {
}
