package com.workzenhr.modules.auth.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Create-custom-role body — mirrors the file-local {@code createSchema} in
 * TS {@code api/roles/route.ts} (POST). Permission-catalog validity and the
 * grant-ceiling rule are service concerns, as in TS.
 */
public record CreateRoleRequest(
        @NotBlank @Size(min = 2, max = 40) String name,
        @Size(max = 200) String description,
        @NotEmpty List<@Size(max = 60) String> permissions
) {
}
