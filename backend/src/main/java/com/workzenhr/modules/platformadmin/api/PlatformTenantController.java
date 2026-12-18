package com.workzenhr.modules.platformadmin.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.platformadmin.application.CreateTenantRequestDto;
import com.workzenhr.modules.platformadmin.application.CreateTenantResponseDto;
import com.workzenhr.modules.platformadmin.application.ListResponseDto;
import com.workzenhr.modules.platformadmin.application.ResetTenantAdminRequestDto;
import com.workzenhr.modules.platformadmin.application.TenantDetailDto;
import com.workzenhr.modules.platformadmin.application.TenantDto;
import com.workzenhr.modules.platformadmin.application.TenantFeatureOverridesDto;
import com.workzenhr.modules.platformadmin.application.TenantListQueryDto;
import com.workzenhr.modules.platformadmin.application.TenantResponseDto;
import com.workzenhr.modules.platformadmin.application.TempPasswordDto;
import com.workzenhr.modules.platformadmin.application.TenantService;
import com.workzenhr.modules.platformadmin.application.UpdateTenantFeatureOverridesRequestDto;
import com.workzenhr.modules.platformadmin.application.UpdateTenantRequestDto;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Port of {@code src/modules/platform-admin/api/platform/tenants/**} routes.
 * Minimum platform roles are enforced on every route through
 * {@link PlatformActorResolver} (see role table in docs/modules/platform-admin.md):
 * list/detail SUPPORT+, create/update/activate/suspend/verify-domain/reset-admin
 * OPERATIONS+, delete/restore SUPER_ADMIN.
 */
@RestController
@RequestMapping("/api/v1/platform/tenants")
public class PlatformTenantController {

    private final TenantService tenantService;

    public PlatformTenantController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @GetMapping
    public ApiResponse<ListResponseDto<TenantDto>> listTenants(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String planKey,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int pageSize) {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPPORT);
        TenantListQueryDto query = new TenantListQueryDto(
                search, status, planKey,
                PlatformActorResolver.clampPage(page),
                PlatformActorResolver.clampPageSize(pageSize));
        return ApiResponse.ok(tenantService.listTenants(query));
    }

    @PostMapping
    public ApiResponse<CreateTenantResponseDto> createTenant(
            HttpServletRequest request,
            @Valid @RequestBody CreateTenantRequestDto body) {
        return ApiResponse.ok(tenantService.createTenant(
                PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS), body,
                PlatformActorResolver.clientIp(request)));
    }

    @GetMapping("/{id}")
    public ApiResponse<TenantDetailDto> getTenantDetail(@PathVariable String id) {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPPORT);
        return ApiResponse.ok(tenantService.getTenantDetail(id));
    }

    @PatchMapping("/{id}")
    public ApiResponse<TenantResponseDto> updateTenant(
            HttpServletRequest request,
            @PathVariable String id,
            @Valid @RequestBody UpdateTenantRequestDto body) {
        return ApiResponse.ok(tenantService.updateTenant(
                PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS), id, body,
                PlatformActorResolver.clientIp(request)));
    }

    @PostMapping("/{id}/activate")
    public ApiResponse<TenantResponseDto> activateTenant(
            HttpServletRequest request, @PathVariable String id) {
        return ApiResponse.ok(tenantService.activateTenant(
                PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS), id,
                PlatformActorResolver.clientIp(request)));
    }

    @PostMapping("/{id}/suspend")
    public ApiResponse<TenantResponseDto> suspendTenant(
            HttpServletRequest request, @PathVariable String id) {
        return ApiResponse.ok(tenantService.suspendTenant(
                PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS), id,
                PlatformActorResolver.clientIp(request)));
    }

    @PostMapping("/{id}/delete")
    public ApiResponse<TenantResponseDto> deleteTenant(
            HttpServletRequest request, @PathVariable String id) {
        return ApiResponse.ok(tenantService.deleteTenant(
                PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPER_ADMIN), id,
                PlatformActorResolver.clientIp(request)));
    }

    @PostMapping("/{id}/restore")
    public ApiResponse<TenantResponseDto> restoreTenant(
            HttpServletRequest request, @PathVariable String id) {
        return ApiResponse.ok(tenantService.restoreTenant(
                PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPER_ADMIN), id,
                PlatformActorResolver.clientIp(request)));
    }

    @PostMapping("/{id}/verify-domain")
    public ApiResponse<TenantResponseDto> verifyTenantDomain(
            HttpServletRequest request, @PathVariable String id) {
        return ApiResponse.ok(tenantService.verifyTenantDomain(
                PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS), id,
                PlatformActorResolver.clientIp(request)));
    }

    @PostMapping("/{id}/reset-admin")
    public ApiResponse<TempPasswordDto> resetTenantAdmin(
            HttpServletRequest request,
            @PathVariable String id,
            @Valid @RequestBody ResetTenantAdminRequestDto body) {
        return ApiResponse.ok(tenantService.resetTenantAdmin(
                PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS), id, body,
                PlatformActorResolver.clientIp(request)));
    }

    /** GET /{id}/feature-overrides - per-tenant module feature overrides (SEC-02). */
    @GetMapping("/{id}/feature-overrides")
    public ApiResponse<TenantFeatureOverridesDto> getTenantFeatureOverrides(@PathVariable String id) {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPPORT);
        return ApiResponse.ok(tenantService.getTenantFeatureOverrides(id));
    }

    /** PATCH /{id}/feature-overrides - replaces the overrides (narrow-only, audited). */
    @PatchMapping("/{id}/feature-overrides")
    public ApiResponse<TenantFeatureOverridesDto> updateTenantFeatureOverrides(
            HttpServletRequest request,
            @PathVariable String id,
            @RequestBody UpdateTenantFeatureOverridesRequestDto body) {
        return ApiResponse.ok(tenantService.updateTenantFeatureOverrides(
                PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS), id, body,
                PlatformActorResolver.clientIp(request)));
    }
}
