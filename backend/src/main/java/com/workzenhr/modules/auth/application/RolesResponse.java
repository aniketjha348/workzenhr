package com.workzenhr.modules.auth.application;

import java.util.List;

/**
 * Roles listing payload ({@code GET /tenant/roles}) — mirrors the TS
 * {@code { defaults, custom, members }} body: built-in role definitions,
 * the tenant's live custom roles, and its live members.
 */
public record RolesResponse(
        List<DefaultRoleResponse> defaults,
        List<CustomRoleResponse> custom,
        List<MemberResponse> members
) {
}
