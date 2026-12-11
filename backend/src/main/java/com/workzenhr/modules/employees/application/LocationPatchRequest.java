package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.Size;

/** Mirror of {@code OrganizationLocationPatchSchema} (all fields optional). */
public record LocationPatchRequest(
        @Size(max = 80) String name,
        @Size(max = 60) String city,
        @Size(max = 200) String address,
        Boolean isHQ) {
}
