package com.workzenhr.modules.auth.application;

import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Update-custom-role body — mirrors the file-local {@code patchSchema} in
 * TS {@code api/roles/[id]/route.ts} (PATCH). Every field is optional;
 * absent fields are left unchanged and {@code description} may be cleared
 * with an explicit {@code null} is indistinguishable here from absent after
 * JSON binding — the implementation must treat {@code null} fields as
 * "no change" (documented divergence risk, see docs/modules/auth.md).
 */
public record UpdateRoleRequest(
        @Size(min = 2, max = 40) String name,
        @Size(max = 200) String description,
        List<@Size(max = 60) String> permissions
) {
}
