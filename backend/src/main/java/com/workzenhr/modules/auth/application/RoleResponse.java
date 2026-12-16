package com.workzenhr.modules.auth.application;

/**
 * Single-role result wrapper — mirrors the TS create/update bodies
 * {@code { role: {...} }}.
 */
public record RoleResponse(
        CustomRoleResponse role
) {
}
