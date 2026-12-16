package com.workzenhr.modules.auth.application;

/**
 * Custom-role delete result — mirrors the TS {@code { ok: true }} body
 * (the delete is a soft delete).
 */
public record DeleteRoleResponse(
        boolean ok
) {
}
