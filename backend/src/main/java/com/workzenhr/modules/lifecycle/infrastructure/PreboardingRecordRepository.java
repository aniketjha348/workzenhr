package com.workzenhr.modules.lifecycle.infrastructure;

import com.workzenhr.modules.lifecycle.domain.PreboardingRecord;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Preboarding records: tenant-scoped reads + invite-token lookup by hash. */
public interface PreboardingRecordRepository extends JpaRepository<PreboardingRecord, String> {

    List<PreboardingRecord> findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId, Pageable pageable);

    Optional<PreboardingRecord> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    /** Invite-token possession check (hash only — raw tokens are never stored). */
    Optional<PreboardingRecord> findByTenantIdAndInviteTokenHashAndDeletedAtIsNull(String tenantId, String inviteTokenHash);
}
