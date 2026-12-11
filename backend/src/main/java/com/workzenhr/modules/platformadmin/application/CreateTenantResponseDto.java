package com.workzenhr.modules.platformadmin.application;

/** TS return shape {@code { tenant, tempPassword }} for console provisioning. */
public record CreateTenantResponseDto(TenantDto tenant, String tempPassword) {
}
