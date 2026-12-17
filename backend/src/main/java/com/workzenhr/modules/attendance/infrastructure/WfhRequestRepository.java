package com.workzenhr.modules.attendance.infrastructure;

import com.workzenhr.modules.attendance.domain.WfhRequest;
import com.workzenhr.modules.attendance.domain.WfhStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data repository for {@link WfhRequest} (V52). Tenant is a mandatory
 * predicate; the decision claim mirrors the swap/correction claim
 * ({@code status = PENDING}) so concurrent deciders cannot both win.
 */
public interface WfhRequestRepository extends JpaRepository<WfhRequest, String> {

    Optional<WfhRequest> findByIdAndTenantId(String id, String tenantId);

    Page<WfhRequest> findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
            String tenantId, String employeeId, Pageable pageable);

    Page<WfhRequest> findByTenantIdAndEmployeeIdAndStatusOrderByCreatedAtDesc(
            String tenantId, String employeeId, WfhStatus status, Pageable pageable);

    Page<WfhRequest> findByTenantIdOrderByCreatedAtDesc(String tenantId, Pageable pageable);

    Page<WfhRequest> findByTenantIdAndStatusOrderByCreatedAtDesc(
            String tenantId, WfhStatus status, Pageable pageable);

    /** Active (PENDING/APPROVED) requests of this employee intersecting the range. */
    List<WfhRequest> findByTenantIdAndEmployeeIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
            String tenantId,
            String employeeId,
            Collection<WfhStatus> statuses,
            LocalDate rangeEnd,
            LocalDate rangeStart);

    /** Active requests starting inside a calendar-month window (monthly cap). */
    List<WfhRequest> findByTenantIdAndEmployeeIdAndStatusInAndStartDateBetween(
            String tenantId,
            String employeeId,
            Collection<WfhStatus> statuses,
            LocalDate from,
            LocalDate to);

    /** Atomic decision claim (PENDING -&gt; APPROVED/REJECTED); 0 when already decided. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update WfhRequest w set w.status = :status, w.approverEmail = :approverEmail, "
            + "w.reviewNote = :reviewNote, w.decidedAt = :decidedAt, w.updatedAt = :updatedAt "
            + "where w.id = :id and w.tenantId = :tenantId and w.status = :pending")
    int claimDecide(
            @Param("id") String id,
            @Param("tenantId") String tenantId,
            @Param("pending") WfhStatus pending,
            @Param("status") WfhStatus status,
            @Param("approverEmail") String approverEmail,
            @Param("reviewNote") String reviewNote,
            @Param("decidedAt") LocalDateTime decidedAt,
            @Param("updatedAt") LocalDateTime updatedAt);

    /** Atomic requester cancellation (PENDING -&gt; CANCELLED); 0 when not own or decided. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update WfhRequest w set w.status = :cancelled, w.updatedAt = :updatedAt "
            + "where w.id = :id and w.tenantId = :tenantId and w.employeeId = :employeeId "
            + "and w.status = :pending")
    int claimCancel(
            @Param("id") String id,
            @Param("tenantId") String tenantId,
            @Param("employeeId") String employeeId,
            @Param("pending") WfhStatus pending,
            @Param("cancelled") WfhStatus cancelled,
            @Param("updatedAt") LocalDateTime updatedAt);
}
