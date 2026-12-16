package com.workzenhr.modules.attendance.biometric.infrastructure;

import com.workzenhr.modules.attendance.biometric.domain.BiometricRawEvent;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Raw payload rows (tenant-scoped; dedup lookups by external id and payload hash). */
@Repository
public interface BiometricRawEventRepository extends JpaRepository<BiometricRawEvent, String> {

    Optional<BiometricRawEvent> findByTenantIdAndDeviceIdAndExternalEventId(
            String tenantId, String deviceId, String externalEventId);

    Optional<BiometricRawEvent> findByTenantIdAndDeviceIdAndPayloadHash(
            String tenantId, String deviceId, String payloadHash);

    Optional<BiometricRawEvent> findByIdAndTenantId(String id, String tenantId);

    /**
     * Retention purge (Wave BI): oldest rows still carrying a raw payload,
     * cross-tenant (the worker runs in platform scope with BYPASSRLS).
     * Only the payload is cleared — normalized rows keep their audit trail.
     */
    @Query("select e from BiometricRawEvent e where e.receivedAt < :cutoff "
            + "and e.rawPayload is not null order by e.receivedAt asc")
    List<BiometricRawEvent> findPurgeCandidates(@Param("cutoff") Instant cutoff, Pageable pageable);

    /** Bulk-clears raw_payload so the purge needs no per-row entity flushes. */
    @Modifying(clearAutomatically = true)
    @Query("update BiometricRawEvent e set e.rawPayload = null "
            + "where e.id in :ids and e.receivedAt < :cutoff and e.rawPayload is not null")
    int clearRawPayloads(@Param("ids") List<String> ids, @Param("cutoff") Instant cutoff);
}
