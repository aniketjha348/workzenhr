package com.workzenhr.modules.auth.infrastructure;

import com.workzenhr.modules.auth.domain.TenantUser;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Tenant login accounts. Every query is tenant-scoped and ignores
 * soft-deleted rows, mirroring the TS Prisma reads in
 * {@code repositories/member.repository.server.ts} and the login/context
 * lookups in the TS services. The linked employee's name/status (employees
 * module) is not joined here — callers resolve it cross-module.
 */
public interface TenantUserRepository extends JpaRepository<TenantUser, String> {

    /** Login + signup owner lookup: {@code findFirst({ tenantId, email, deletedAt: null })}. */
    Optional<TenantUser> findByTenantIdAndEmailAndDeletedAtIsNull(String tenantId, String email);

    /**
     * Foundation-wave tenant login lookup by email across tenants (live rows
     * only). The tenant-module slug-to-id registry is not reachable from auth
     * yet, so login verifies the password against the candidate(s) and binds
     * the session to the authenticated row's {@code tenantId} (server-derived,
     * never client-supplied); multiple password-matching candidates fail
     * closed. See {@code AuthServiceImpl} javadoc.
     */
    List<TenantUser> findByEmailAndDeletedAtIsNull(String email);

    /** Member reads ({@code findMemberById} / role routes): id within one tenant, live rows only. */
    Optional<TenantUser> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    /** Session resolution by linked employee ({@code employeeId} is unique). */
    Optional<TenantUser> findByEmployeeIdAndDeletedAtIsNull(String employeeId);

    /** Roles listing members: {@code findMany({ tenantId, deletedAt: null }, orderBy createdAt)}. */
    List<TenantUser> findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc(String tenantId);

    /** Role-in-use guard for custom-role delete. */
    long countByTenantIdAndCustomRoleIdAndDeletedAtIsNull(String tenantId, String customRoleId);

    /** Email-verification confirm: live rows by the stored token hash (Wave AE). */
    Optional<TenantUser> findByEmailVerificationTokenHashAndDeletedAtIsNull(String tokenHash);

    /** Password-reset confirm: live rows by the stored token hash (host-unbound request). */
    Optional<TenantUser> findByPasswordResetTokenHashAndDeletedAtIsNull(String tokenHash);

    /** Password-reset confirm on a tenant host: token hash scoped to the resolved tenant. */
    Optional<TenantUser> findByTenantIdAndPasswordResetTokenHashAndDeletedAtIsNull(
            String tenantId, String tokenHash);

    /** Seat usage for entitlement checks: live users of one tenant (Wave AE). */
    long countByTenantIdAndDeletedAtIsNull(String tenantId);

    /** Platform dashboard: live (non-soft-deleted) tenant users across all tenants. */
    long countByDeletedAtIsNull();

    /** Last-owner guard: other owners whose status is not DISABLED (excludes soft-deleted). */
    long countByTenantIdAndRoleAndStatusNotAndIdNotAndDeletedAtIsNull(
            String tenantId, String role, String status, String userId);
}
