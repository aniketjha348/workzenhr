package com.workzenhr.modules.leave.infrastructure;

import com.workzenhr.modules.leave.domain.LeaveRequestSegment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Per-leave-year segments of a LeaveRequest. TS reads/writes these only
 * inside the create/decide transactions (tx client); this repo is for the
 * future impl's transactional use plus read-side lookups.
 */
public interface LeaveRequestSegmentRepository extends JpaRepository<LeaveRequestSegment, String> {

    List<LeaveRequestSegment> findByLeaveRequestIdOrderByYearAsc(String leaveRequestId);

    List<LeaveRequestSegment> findByTenantIdAndYear(String tenantId, Integer year);

    void deleteByLeaveRequestId(String leaveRequestId);
}
