package com.workzenhr.modules.platformadmin.application;

/**
 * Tenant lifecycle + directory operations — interface only (no impl in this port wave).
 * Port of {@code tenant.service.server.ts} and its split siblings
 * ({@code tenant-query}, {@code tenant-create}, {@code tenant-update},
 * {@code tenant-lifecycle}, {@code tenant-reset-admin} services).
 * Implementations must: enforce the lifecycle state machine, revoke tenant
 * sessions on suspend/delete/reset, write PlatformAuditLog rows, and delegate
 * provisioning to the auth module's tenant-provisioning (cross-module TODO).
 * {@code ip} may be null.
 */
public interface TenantService {

    ListResponseDto<TenantDto> listTenants(TenantListQueryDto query);

    TenantDetailDto getTenantDetail(String id);

    CreateTenantResponseDto createTenant(PlatformActorContextDto actor, CreateTenantRequestDto body, String ip);

    TenantResponseDto updateTenant(PlatformActorContextDto actor, String id, UpdateTenantRequestDto body, String ip);

    TenantResponseDto activateTenant(PlatformActorContextDto actor, String id, String ip);

    TenantResponseDto suspendTenant(PlatformActorContextDto actor, String id, String ip);

    TenantResponseDto deleteTenant(PlatformActorContextDto actor, String id, String ip);

    TenantResponseDto restoreTenant(PlatformActorContextDto actor, String id, String ip);

    TempPasswordDto resetTenantAdmin(PlatformActorContextDto actor, String id, ResetTenantAdminRequestDto body, String ip);

    /** Verifies the tenant custom domain via DNS TXT lookup (token = tenant id). Wave AE. */
    TenantResponseDto verifyTenantDomain(PlatformActorContextDto actor, String id, String ip);

    /**
     * Current per-tenant feature overrides (SEC-02). Tenant-scoped read; a
     * missing tenant is 404.
     */
    TenantFeatureOverridesDto getTenantFeatureOverrides(String id);

    /**
     * Replaces a tenant's feature overrides (SEC-02). Values only narrow the
     * global platform switches; null/empty clears them. Writes a platform
     * audit row.
     */
    TenantFeatureOverridesDto updateTenantFeatureOverrides(
            PlatformActorContextDto actor, String id, UpdateTenantFeatureOverridesRequestDto body, String ip);
}
