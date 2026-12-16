package com.workzenhr.modules.platformadmin.application;

import java.util.List;

/** {@code users} block of {@code GET /api/v1/platform/tenants/{id}}: {@code { rows }}. */
public record TenantUsersDto(List<TenantUserDto> rows) {
}
