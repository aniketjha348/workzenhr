package com.workzenhr.modules.attendance.infrastructure;

import com.workzenhr.modules.attendance.domain.ShiftSwapRequest;
import com.workzenhr.modules.attendance.domain.ShiftSwapStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data repository for {@link ShiftSwapRequest} (V13). Tenant is a
 * mandatory predicate; the decision claim mirrors the correction review
 * claim ({@code status = PENDING}) so concurrent deciders cannot both win.
 */
public interface ShiftSwapRequestRepository
        extends JpaRepository<ShiftSwapRequest, String>, JpaSpecificationExecutor<ShiftSwapRequest> {

    Optional<ShiftSwapRequest> findByIdAndTenantId(String id, String tenantId);

    boolean existsByTenantIdAndRequesterEmployeeIdAndSwapDateAndStatus(
            String tenantId, String requesterEmployeeId, LocalDate swapDate, ShiftSwapStatus status);

    /** Atomic decision claim (PENDING -&gt; APPROVED/REJECTED); 0 when already decided. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            "update ShiftSwapRequest s set s.status = :status, s.approverEmail = :approverEmail, "
                    + "s.reviewNote = :reviewNote, s.decidedAt = :decidedAt, s.updatedAt = :updatedAt "
                    + "where s.id = :id and s.tenantId = :tenantId and s.status = :pending")
    int claimDecide(
            @Param("id") String id,
            @Param("tenantId") String tenantId,
            @Param("pending") ShiftSwapStatus pending,
            @Param("status") ShiftSwapStatus status,
            @Param("approverEmail") String approverEmail,
            @Param("reviewNote") String reviewNote,
            @Param("decidedAt") LocalDateTime decidedAt,
            @Param("updatedAt") LocalDateTime updatedAt);
}
