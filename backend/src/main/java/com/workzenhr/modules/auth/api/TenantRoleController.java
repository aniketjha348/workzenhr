package com.workzenhr.modules.auth.api;

import com.workzenhr.modules.auth.application.CreateRoleRequest;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.auth.application.DeleteRoleResponse;
import com.workzenhr.modules.auth.application.RoleResponse;
import com.workzenhr.modules.auth.application.RoleService;
import com.workzenhr.modules.auth.application.RolesResponse;
import com.workzenhr.modules.auth.application.UpdateRoleRequest;
import com.workzenhr.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Custom-role administration — real frontend path {@code /api/v1/tenant/roles}
 * (TS stubs in {@code src/app/api/v1/tenant/roles/**}, implementations in
 * {@code src/modules/auth/api/roles/**}). The actor is resolved through
 * {@link CurrentUserProvider} with the {@code roles:manage} permission,
 * mirroring TS {@code requireTenantContext({ permission: "roles:manage" })};
 * the tenant-maintenance write gate is an implementation TODO.
 */
@RestController
@RequestMapping("/api/v1/tenant/roles")
public class TenantRoleController {

    private final RoleService roleService;
    private final CurrentUserProvider currentUserProvider;

    public TenantRoleController(RoleService roleService, CurrentUserProvider currentUserProvider) {
        this.roleService = roleService;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET /api/v1/tenant/roles — defaults + custom roles + members. */
    @GetMapping
    public ApiResponse<RolesResponse> listRoles() {
        return ApiResponse.ok(roleService.listRoles(
                currentUserProvider.requireTenantUser("roles:manage")));
    }

    /** POST /api/v1/tenant/roles — create a custom role. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<RoleResponse> createRole(@Valid @RequestBody CreateRoleRequest request) {
        return ApiResponse.ok(roleService.createRole(
                currentUserProvider.requireTenantUser("roles:manage"), request));
    }

    /** PATCH /api/v1/tenant/roles/{id} — update a custom role. */
    @PatchMapping("/{id}")
    public ApiResponse<RoleResponse> updateRole(
            @PathVariable String id,
            @Valid @RequestBody UpdateRoleRequest request) {
        return ApiResponse.ok(roleService.updateRole(
                currentUserProvider.requireTenantUser("roles:manage"), id, request));
    }

    /** DELETE /api/v1/tenant/roles/{id} — soft-delete a custom role. */
    @DeleteMapping("/{id}")
    public ApiResponse<DeleteRoleResponse> deleteRole(@PathVariable String id) {
        return ApiResponse.ok(roleService.deleteRole(
                currentUserProvider.requireTenantUser("roles:manage"), id));
    }
}
