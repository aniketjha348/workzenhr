package com.workzenhr.platform.tenant;

/**
 * Self-serve workspace provisioning contract used by the public signup flow.
 * Lives in the tenant foundation so the auth module never imports the
 * platformadmin/billing business modules (ArchUnit boundary). The adapter is
 * platformadmin-owned and runs the tenant + trial-subscription + owner-login
 * writes in the caller's transaction.
 *
 * <p>Identity rules for implementors:
 * <ul>
 *   <li>{@code slug} has already been format/reserved-name checked by the
 *       caller; the adapter still enforces case-insensitive uniqueness and
 *       must fail with a {@code CONFLICT} business error on a clash.</li>
 *   <li>{@code ownerPasswordHash} is a ready hash produced by the auth
 *       module's {@code PasswordHasher} — this port never sees a plaintext
 *       password and never hashes or generates one.</li>
 *   <li>An unknown/inactive {@code planKey} must fail with a
 *       {@code VALIDATION_FAILED} business error (billing port behaviour).</li>
 * </ul>
 */
public interface TenantProvisioningPort {

    /** Inputs for one self-serve workspace. */
    record ProvisionRequest(
            String tenantName,
            String slug,
            String industry,
            String companySize,
            String ownerName,
            String ownerEmail,
            String ownerPasswordHash,
            String planKey) {
    }

    /** Facts the auth module needs to mint the owner's first session. */
    record ProvisionedOwner(
            String tenantId,
            String userId,
            String slug,
            String tenantName,
            String ownerEmail,
            String ownerRole,
            String ownerStatus,
            /** Linked owner employee profile, or {@code null} when this deployment has no employees module. */
            String ownerEmployeeId) {
    }

    /**
     * Creates the workspace, its trial subscription and the owner login in one
     * transaction. The owner account is created {@code ACTIVE} with the
     * supplied password hash (no temporary password, no forced change).
     */
    ProvisionedOwner provisionWorkspace(ProvisionRequest request);
}
