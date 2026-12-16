package com.workzenhr.modules.platformadmin.application;

/**
 * Port of {@code PlatformUserPatchSchema} ({@code validators/platform-user.schema.ts}).
 * {@code role}: SUPER_ADMIN | OPERATIONS | SUPPORT; {@code status}: ACTIVE | DISABLED.
 * At least one must be present (TS refine; enforced by the future impl).
 */
public record UpdatePlatformUserRequestDto(
        String role,
        String status) {
}
