package com.workzenhr.modules.payroll.infrastructure;

import com.workzenhr.modules.payroll.domain.PayrollContractorSession;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Contractor portal session access (Wave U3; V32). The digest lookup is
 * deliberately NOT tenant-scoped — the public portal has no
 * session/tenant, so the token digest itself identifies the session
 * (same unscoped-lookup pattern as
 * {@code PayrollContractorRepository.findByPortalTokenHash}); the tenant
 * is then taken from the session row for every payslip read. The
 * partial unique index on {@code token_hash} WHERE {@code revoked_at IS
 * NULL} (V32) is the database backstop behind that lookup key.
 */
public interface PayrollContractorSessionRepository extends JpaRepository<PayrollContractorSession, String> {

    /** Portal-session lookup by SHA-256 digest; empty for unknown digests. */
    Optional<PayrollContractorSession> findByTokenHash(String tokenHash);

    /**
     * Revokes every still-live session of one contractor (portal-token
     * rotation: the long-lived token is burned and its derivative
     * sessions die with it). Returns the number of rows revoked.
     */
    @Modifying(clearAutomatically = true)
    @Query("update PayrollContractorSession s set s.revokedAt = :revokedAt "
            + "where s.tenantId = :tenantId and s.contractorId = :contractorId and s.revokedAt is null")
    int revokeAllLiveForContractor(@Param("tenantId") String tenantId,
                                   @Param("contractorId") String contractorId,
                                   @Param("revokedAt") OffsetDateTime revokedAt);
}
