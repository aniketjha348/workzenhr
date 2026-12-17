package com.workzenhr.modules.auth.infrastructure;

import com.workzenhr.modules.auth.domain.PlatformUser;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Platform (operator-console) login accounts. Mirrors the TS lookup
 * {@code platformUser.findFirst({ email, deletedAt: null })} in
 * {@code platform-login.service.server.ts} / {@code getPlatformContext}.
 */
public interface PlatformUserRepository extends JpaRepository<PlatformUser, String> {

    Optional<PlatformUser> findByEmailAndDeletedAtIsNull(String email);

    /** Password-reset confirm: live platform rows by the stored token hash. */
    Optional<PlatformUser> findByPasswordResetTokenHashAndDeletedAtIsNull(String tokenHash);

    // --- Merged from platformadmin's repository at integration (2026-12-09):
    // PlatformUser ka ek hi owner hoga — auth (identity foundation).
    // platformadmin service impls is repository ko foundation dependency ki tarah use karenge.

    Optional<PlatformUser> findByEmail(String email);

    boolean existsByEmail(String email);

    /** Live (non-deleted) platform users, oldest first — TS list order. */
    List<PlatformUser> findAllByDeletedAtIsNullOrderByCreatedAtAsc();

    Optional<PlatformUser> findFirstByIdAndDeletedAtIsNull(String id);

    /** Last-super-admin guard count (TS runs it under a FOR UPDATE lock in a transaction). */
    long countByRoleAndStatusAndDeletedAtIsNullAndIdNot(String role, String status, String id);
}
