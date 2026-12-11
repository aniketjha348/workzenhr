package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Mirror of {@code OrganizationLocationCreateSchema}. */
public record LocationCreateRequest(
        @NotBlank @Size(max = 80) String name,
        @Size(max = 60) String city,
        @Size(max = 200) String address,
        Boolean isHQ) {
}
