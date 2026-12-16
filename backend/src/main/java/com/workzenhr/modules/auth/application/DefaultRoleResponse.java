package com.workzenhr.modules.auth.application;

import java.util.List;

/**
 * One built-in (default) tenant role row of the roles listing — mirrors the
 * TS {@code defaults} entries {@code { role, label, permissions }} built from
 * the shared role constants. Built-in definitions themselves are shared
 * kernel data, not stored rows.
 */
public record DefaultRoleResponse(
        String role,
        String label,
        List<String> permissions
) {
}
