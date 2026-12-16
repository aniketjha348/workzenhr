package com.workzenhr.platform.tenant;

/**
 * Seeds a new workspace's basic organization structure (one department, one
 * designation, one office location) so the org chart, employee form pickers
 * and the owner's profile are not blank on day one.
 *
 * <p>Lives in the tenant foundation: the provisioning adapter is
 * platformadmin-owned and must not import the employees module. The adapter
 * lives in employees infrastructure and runs inside the caller's transaction.
 * Non-destructive: when the tenant already has rows, the first live row of
 * each kind is returned instead of creating duplicates.
 */
public interface OrgDefaultsPort {

    /** Ids of the (created or pre-existing) defaults; components may be {@code null} on a blank tenant id. */
    record OrgDefaults(String departmentId, String designationId, String locationId) {
    }

    OrgDefaults seedDefaults(String tenantId);
}
