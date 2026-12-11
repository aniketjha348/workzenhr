package com.workzenhr.modules.auth.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import org.springframework.stereotype.Service;

/**
 * Placeholder until the roles wave lands the full TS logic (permission
 * catalog validity, grant ceiling, role-in-use guard, OWNER-only member
 * changes — see {@link RoleService} javadoc). Every operation fails honestly
 * with 503 instead of faking success; controllers already gate callers
 * through {@code CurrentUserProvider.requireTenantUser("roles:manage")}.
 */
@Service
public class RoleServiceImpl implements RoleService {

    private static BusinessException unavailable() {
        return new BusinessException(ErrorCodes.INTERNAL_ERROR, 503,
                "Role administration is not yet available in the Java backend.");
    }

    @Override
    public RolesResponse listRoles(CurrentUser actor) {
        throw unavailable();
    }

    @Override
    public RoleResponse createRole(CurrentUser actor, CreateRoleRequest request) {
        throw unavailable();
    }

    @Override
    public RoleResponse updateRole(CurrentUser actor, String roleId, UpdateRoleRequest request) {
        throw unavailable();
    }

    @Override
    public DeleteRoleResponse deleteRole(CurrentUser actor, String roleId) {
        throw unavailable();
    }

    @Override
    public MemberRoleChangeResponse changeMemberRole(CurrentUser actor, String userId,
                                                     MemberRoleChangeRequest request) {
        throw unavailable();
    }
}
