package com.workzenhr.modules.platformadmin.application;

import java.time.Instant;

/** Port of {@code PlatformUserDTO} in {@code D:\hrms\src\modules\platform-admin\types.ts}. */
public record PlatformUserDto(
        String id,
        String name,
        String email,
        String role,
        String status,
        Instant lastLoginAt,
        Instant createdAt) {
}
