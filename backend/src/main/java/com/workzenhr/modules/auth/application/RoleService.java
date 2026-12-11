package com.workzenhr.modules.auth.application;

/**
 * Custom-role administration and member-role assignment — port of TS
 * {@code api/roles/route.ts}, {@code api/roles/[id]/route.ts} and
 * {@code services/member-role.service.server.ts} (via
 * {@code repositories/member.repository.server.ts}). Every operation is
 * scoped to the actor's session tenant; the actor is the already-resolved
 * tenant caller (controllers obtain it via
 * {@link CurrentUserProvider#requireTenantUser(String)} with
 * {@code "roles:manage"}, mirroring TS {@code requireTenantContext}).
 *
 * <p>Rules the implementation must preserve from TS: permission-catalog
 * validity, the grant ceiling (a non-owner cannot grant permissions they do
 * not hold, nor edit their own custom role), role-in-use delete block,
 * OWNER-only member-role changes with self-change and last-owner guards,
 * and audit writes (cross-module TODO in docs/modules/auth.md).
 */
public interface RoleService {

    /** Built-in defaults + the tenant's custom roles + its members. */
    RolesResponse listRoles(CurrentUser actor);

    /** Creates a custom role (201 in TS). */
    RoleResponse createRole(CurrentUser actor, CreateRoleRequest request);

    /** Updates a custom role's name/description/permissions (soft-deleted = not found). */
    RoleResponse updateRole(CurrentUser actor, String roleId, UpdateRoleRequest request);

    /** Soft-deletes a custom role; blocked while members still use it. */
    DeleteRoleResponse deleteRole(CurrentUser actor, String roleId);

    /** Changes one member's default or custom role (OWNER-only in TS). */
    MemberRoleChangeResponse changeMemberRole(CurrentUser actor, String userId, MemberRoleChangeRequest request);
}
