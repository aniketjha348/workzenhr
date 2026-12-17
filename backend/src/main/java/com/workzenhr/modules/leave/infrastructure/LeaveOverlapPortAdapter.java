package com.workzenhr.modules.leave.infrastructure;

import com.workzenhr.platform.tenant.EmployeeLeaveOverlapPort;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Leave-owned adapter for {@link EmployeeLeaveOverlapPort}: reads
 * {@code leave_request} through the existing overlap query using the same
 * PENDING/APPROVED statuses the leave create flow guards on, so Work From Home
 * can validate date conflicts without importing the leave module.
 */
@Component
@Transactional(readOnly = true)
public class LeaveOverlapPortAdapter implements EmployeeLeaveOverlapPort {

    private static final List<String> ACTIVE_STATUSES = List.of("PENDING", "APPROVED");

    private final LeaveRequestRepository leaveRequestRepository;

    public LeaveOverlapPortAdapter(LeaveRequestRepository leaveRequestRepository) {
        this.leaveRequestRepository = leaveRequestRepository;
    }

    @Override
    public boolean hasActiveLeave(String tenantId, String employeeId, LocalDate from, LocalDate to) {
        if (tenantId == null || employeeId == null || from == null || to == null) {
            return false;
        }
        return leaveRequestRepository.findOverlappingRequest(
                tenantId, employeeId, ACTIVE_STATUSES, from.toString(), to.toString()).isPresent();
    }
}
