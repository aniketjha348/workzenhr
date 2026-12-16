package com.workzenhr.modules.documents.infrastructure;

import com.workzenhr.modules.documents.domain.LetterRequest;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Port of the request queries in {@code repositories/letter.repository.server.ts}.
 * The guarded {@code updateMany} transitions (status-checked so concurrent
 * approve/reject/issue cannot both apply) are expressed as modifying queries
 * returning the affected row count.
 */
public interface LetterRequestRepository extends JpaRepository<LetterRequest, String> {

    Optional<LetterRequest> findByIdAndTenantId(String id, String tenantId);

    Page<LetterRequest> findByTenantIdOrderByCreatedAtDesc(String tenantId, Pageable pageable);

    Page<LetterRequest> findByTenantIdAndStatusOrderByCreatedAtDesc(
            String tenantId, String status, Pageable pageable);

    Page<LetterRequest> findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
            String tenantId, String employeeId, Pageable pageable);

    Page<LetterRequest> findByTenantIdAndEmployeeIdAndStatusOrderByCreatedAtDesc(
            String tenantId, String employeeId, String status, Pageable pageable);

    long countByTenantIdAndTemplateId(String tenantId, String templateId);

    long countByTenantIdAndStatusAndIssuedAtBetween(String tenantId, String status, Instant from, Instant to);

    /** PENDING-only approve/reject flip; returns 1 iff this call decided the request. */
    @Modifying
    @Query(
            "update LetterRequest r set r.status = :status, r.decidedBy = :decidedBy,"
                    + " r.decidedAt = :decidedAt, r.reviewNote = :reviewNote"
                    + " where r.id = :id and r.tenantId = :tenantId and r.status = 'PENDING'")
    int decidePending(
            @Param("id") String id,
            @Param("tenantId") String tenantId,
            @Param("status") String status,
            @Param("decidedBy") String decidedBy,
            @Param("decidedAt") Instant decidedAt,
            @Param("reviewNote") String reviewNote);

    /**
     * Status-guarded issue write from PENDING/APPROVED; returns 1 iff applied.
     * TS only overwrites reviewNote when provided — the implementation may
     * use a variant without the reviewNote assignment in that case.
     */
    @Modifying
    @Query(
            "update LetterRequest r set r.status = 'ISSUED', r.letterBody = :letterBody,"
                    + " r.serialNumber = :serialNumber, r.issuedAt = :issuedAt,"
                    + " r.decidedBy = :decidedBy, r.decidedAt = :decidedAt, r.reviewNote = :reviewNote"
                    + " where r.id = :id and r.tenantId = :tenantId and r.status in ('PENDING', 'APPROVED')")
    int issuePendingOrApproved(
            @Param("id") String id,
            @Param("tenantId") String tenantId,
            @Param("letterBody") String letterBody,
            @Param("serialNumber") String serialNumber,
            @Param("issuedAt") Instant issuedAt,
            @Param("decidedBy") String decidedBy,
            @Param("decidedAt") Instant decidedAt,
            @Param("reviewNote") String reviewNote);
}
