package com.workzenhr.modules.auth.api;

import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.application.MemberRoleChangeRequest;
import com.workzenhr.modules.auth.application.MemberRoleChangeResponse;
import com.workzenhr.modules.auth.application.RoleService;
import com.workzenhr.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Member-role assignment — real frontend path
 * {@code /api/v1/tenant/members/{userId}/role} (TS stub in
 * {@code src/app/api/v1/tenant/members/[userId]/role}, implementation in
 * {@code src/modules/auth/api/members/[userId]/role/route.ts}). The actor is
 * resolved through {@link CurrentUserProvider} with {@code roles:manage};
 * the OWNER-only rule is enforced in the service, as in TS.
 */
@RestController
@RequestMapping("/api/v1/tenant/members")
public class MemberRoleController {

    private final RoleService roleService;
    private final CurrentUserProvider currentUserProvider;

    public MemberRoleController(RoleService roleService, CurrentUserProvider currentUserProvider) {
        this.roleService = roleService;
        this.currentUserProvider = currentUserProvider;
    }

    /** PATCH /api/v1/tenant/members/{userId}/role — change a member's role. */
    @PatchMapping("/{userId}/role")
    public ApiResponse<MemberRoleChangeResponse> changeMemberRole(
            @PathVariable String userId,
            @Valid @RequestBody MemberRoleChangeRequest request) {
        return ApiResponse.ok(roleService.changeMemberRole(
                currentUserProvider.requireTenantUser("roles:manage"), userId, request));
    }
}
