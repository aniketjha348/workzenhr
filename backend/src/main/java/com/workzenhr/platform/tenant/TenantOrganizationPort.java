package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Read/write contract for the tenant organization profile (settings org
 * section). Lives in the tenant foundation so business modules (settings,
 * leave) never import the platformadmin-owned {@code Tenant} entity
 * (ArchUnit: foundation must not depend on business modules; adapters live
 * in the owning module's infrastructure).
 *
 * <p>The tenant id must always come from the authenticated session /
 * server-resolved context — never from a client-supplied header or body
 * field as authorization. {@link #save} applies only the editable profile
 * fields of the supplied data (see {@link TenantOrganizationData}); id,
 * slug, status and createdAt are never overwritten from the payload.
 * Callers must validate payload constraints before calling {@code save};
 * this port persists what it is given.
 */
public interface TenantOrganizationPort {

    /** Full organization profile of the given tenant, or empty when missing. */
    Optional<TenantOrganizationData> findById(String tenantId);

    /**
     * Persist the editable organization fields of {@code data} for the
     * tenant identified by {@code data.tenantId()} (falling back to
     * {@code data.id()}), returning the re-read profile, or empty when the
     * tenant row no longer exists. Fields that are {@code null} in the
     * payload are left unchanged (a plain record cannot distinguish absent
     * from explicit JSON null — documented settings limitation).
     */
    Optional<TenantOrganizationData> save(TenantOrganizationData data);
}
