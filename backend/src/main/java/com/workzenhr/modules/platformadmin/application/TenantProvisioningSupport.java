package com.workzenhr.modules.platformadmin.application;

import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.platformadmin.domain.Tenant;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
import com.workzenhr.platform.tenant.TenantEntitlementPort.Entitlement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Non-transactional provisioning construction formerly inline in
 * {@code TenantServiceImpl#createTenant}: idempotent-replay matching, the new
 * {@link Tenant} entity, and the owner {@link TenantUser} input.
 *
 * <p>Plain static helper with no Spring proxy and no {@code @Transactional}:
 * the facade keeps the {@code @Transactional} orchestration - slug replay
 * lookup, slug-clash guard, entity save, {@code provisionTrial} call, the
 * seat-limit check before minting, temp-password generation/hashing, owner
 * save and audit write all still run, in the same order, inside the facade
 * transaction. This helper only builds values / evaluates the replay predicate
 * (including its entitlement-port lookup) from within that transaction.
 */
final class TenantProvisioningSupport {

    private TenantProvisioningSupport() {
    }

    /**
     * Idempotent-replay predicate: same (normalized) owner email and same plan
     * (or no known existing plan) on a non-deleted workspace. The entitlement
     * lookup is evaluated unconditionally when a port is present, exactly as
     * the original inline code did.
     */
    static boolean matchesReplay(Tenant existing, CreateTenantRequestDto body,
                                 TenantEntitlementPort entitlementPort) {
        String wantEmail = TenantServiceSupport.normalizeEmail(body.ownerEmail());
        boolean sameOwner = Objects.equals(existing.getOwnerEmail(), wantEmail);
        String existingPlan = entitlementPort == null ? null
                : entitlementPort.findByTenantId(existing.getId()).map(Entitlement::planKey).orElse(null);
        boolean samePlan = existingPlan == null || Objects.equals(existingPlan, body.planKey());
        return sameOwner && samePlan && !TenantServiceSupport.isDeleted(existing);
    }

    static Tenant buildTenant(CreateTenantRequestDto body, String slug, Instant now) {
        Tenant tenant = new Tenant();
        tenant.setName(TenantServiceSupport.trimmed(body.name()));
        tenant.setSlug(slug);
        tenant.setStatus("ACTIVE");
        tenant.setOwnerName(TenantServiceSupport.trimmed(body.ownerName()));
        tenant.setOwnerEmail(TenantServiceSupport.normalizeEmail(body.ownerEmail()));
        tenant.setIndustry(TenantServiceSupport.blankToNull(body.industry()));
        tenant.setCreatedAt(now);
        tenant.setUpdatedAt(now);
        return tenant;
    }

    static TenantUser buildOwner(String tenantId, String ownerEmail, String passwordHash) {
        TenantUser owner = new TenantUser();
        owner.setTenantId(tenantId);
        owner.setEmail(ownerEmail);
        owner.setPasswordHash(passwordHash);
        owner.setRole("OWNER");
        owner.setStatus("ACTIVE");
        owner.setMustChangePassword(true);
        owner.setEmailVerified(false);
        owner.setFailedLoginCount(0);
        owner.setTotpEnabled(false);
        owner.setCreatedAt(LocalDateTime.now());
        owner.setUpdatedAt(LocalDateTime.now());
        return owner;
    }
}
