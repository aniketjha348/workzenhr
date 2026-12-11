package com.workzenhr.modules.platformadmin.application;

import java.time.Instant;

/**
 * Port of {@code TenantUserDTO} in {@code D:\hrms\src\modules\platform-admin\types.ts}.
 * TenantUser is auth-owned; this is a read projection for tenant detail only
 * ({@code employeeId}/{@code customRoleId} are foreign ids, not entities here).
 */
public record TenantUserDto(
        String id,
        String email,
        String role,
        String customRoleId,
        String customRoleName,
        String status,
        Instant lastLoginAt,
        String employeeId,
        String employeeName,
        Instant createdAt) {
}
