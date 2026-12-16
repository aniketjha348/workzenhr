package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Mirror of {@code OrganizationTeamCreateSchema}. */
public record TeamCreateRequest(
        @NotBlank @Size(max = 80) String name,
        @Size(max = 400) String description,
        @Size(max = 64) String departmentId,
        @Size(max = 64) String leadEmployeeId) {
}
