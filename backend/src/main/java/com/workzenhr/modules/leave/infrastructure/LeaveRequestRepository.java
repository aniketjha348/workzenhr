package com.workzenhr.modules.leave.infrastructure;

import com.workzenhr.modules.leave.domain.LeaveRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Port of {@code repositories/leave-request.repository.server.ts}
 * (scoped paginated list newest-first, initial fetch, overlap pre-check,
 * post-response status re-check, type usage count, calendar range read).
 * NOTE: TS uses create/decision flows inside a tenant RLS transaction
 * (advisory lock + balance row locks + status-guarded claims) - the future
 * service impl must keep those in one @Transactional method and must not
 * call these global-client helpers mid-transaction (see leave.md).
 */
public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, String> {

    Page<LeaveRequest> findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
            String tenantId, String employeeId, Pageable pageable);

    Page<LeaveRequest> findByTenantIdAndEmployeeIdAndStatusOrderByCreatedAtDesc(
            String tenantId, String employeeId, String status, Pageable pageable);

    /** scope=team: caller's own requests plus direct reports. */
    Page<LeaveRequest> findByTenantIdAndEmployeeIdInOrderByCreatedAtDesc(
            String tenantId, Collection<String> employeeIds, Pageable pageable);

    Page<LeaveRequest> findByTenantIdAndEmployeeIdInAndStatusOrderByCreatedAtDesc(
            String tenantId, Collection<String> employeeIds, String status, Pageable pageable);

    /** scope=all/team-without-employee-profile. */
    Page<LeaveRequest> findByTenantIdOrderByCreatedAtDesc(String tenantId, Pageable pageable);

    Page<LeaveRequest> findByTenantIdAndStatusOrderByCreatedAtDesc(
            String tenantId, String status, Pageable pageable);

    Optional<LeaveRequest> findByIdAndTenantId(String id, String tenantId);

    /**
     * Overlap guard: PENDING/APPROVED requests of this employee whose
     * [startDate, endDate] intersects [rangeStart, rangeEnd]
     * (YYYY-MM-DD strings compare lexicographically, as in TS).
     */
    @Query("select r from LeaveRequest r where r.tenantId = :tenantId "
            + "and r.employeeId = :employeeId and r.status in :statuses "
            + "and r.startDate <= :rangeEnd and r.endDate >= :rangeStart")
    Optional<LeaveRequest> findOverlappingRequest(
            @Param("tenantId") String tenantId,
            @Param("employeeId") String employeeId,
            @Param("statuses") Collection<String> statuses,
            @Param("rangeStart") String rangeStart,
            @Param("rangeEnd") String rangeEnd);

    /**
     * LEAVE-02: atomic status-guarded transition. Exactly one decision can move
     * a PENDING request (approve/reject/cancel); the loser gets 0 rows and a
     * 409 instead of double-applying balance/ledger effects.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update LeaveRequest r set r.status = :newStatus, r.reviewerEmail = :reviewerEmail, "
            + "r.reviewNote = :note, r.reviewedAt = :reviewedAt "
            + "where r.id = :id and r.tenantId = :tenantId and r.status = :expectedStatus")
    int claimDecision(@Param("id") String id,
                      @Param("tenantId") String tenantId,
                      @Param("expectedStatus") String expectedStatus,
                      @Param("newStatus") String newStatus,
                      @Param("reviewerEmail") String reviewerEmail,
                      @Param("note") String note,
                      @Param("reviewedAt") Instant reviewedAt);

    /** Post-response re-read before materialising an approval chain. */
    @Query("select r.status from LeaveRequest r where r.id = :id")
    Optional<String> findStatusById(@Param("id") String id);

    /** DELETE /leave/types/[id] - a type with any requests cannot be deleted. */
    long countByTenantIdAndLeaveTypeId(String tenantId, String leaveTypeId);

    /** GET /leave/calendar: approved requests overlapping the month window. */
    @Query("select r from LeaveRequest r where r.tenantId = :tenantId "
            + "and r.status = :status "
            + "and r.startDate <= :windowEnd and r.endDate >= :windowStart")
    List<LeaveRequest> findApprovedInRange(
            @Param("tenantId") String tenantId,
            @Param("status") String status,
            @Param("windowStart") String windowStart,
            @Param("windowEnd") String windowEnd);
}
