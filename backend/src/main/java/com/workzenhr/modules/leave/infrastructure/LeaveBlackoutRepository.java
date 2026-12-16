package com.workzenhr.modules.leave.infrastructure;

import com.workzenhr.modules.leave.domain.LeaveBlackout;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** V16 blackout ranges (tenant-scoped; null leave type = all types). */
public interface LeaveBlackoutRepository extends JpaRepository<LeaveBlackout, String> {

    List<LeaveBlackout> findByTenantIdOrderByDateFromAsc(String tenantId);

    Optional<LeaveBlackout> findByIdAndTenantId(String id, String tenantId);

    /**
     * Blackouts (for this type or all types) overlapping [rangeStart, rangeEnd].
     * YYYY-MM-DD strings compare lexicographically, as in LeaveRequest dates.
     */
    @Query("select b from LeaveBlackout b where b.tenantId = :tenantId "
            + "and (b.leaveType is null or b.leaveType.id = :leaveTypeId) "
            + "and b.dateFrom <= :rangeEnd and b.dateTo >= :rangeStart "
            + "order by b.dateFrom asc")
    List<LeaveBlackout> findOverlapping(
            @Param("tenantId") String tenantId,
            @Param("leaveTypeId") String leaveTypeId,
            @Param("rangeStart") String rangeStart,
            @Param("rangeEnd") String rangeEnd);
}
