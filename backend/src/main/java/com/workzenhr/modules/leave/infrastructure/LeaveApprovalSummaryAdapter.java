package com.workzenhr.modules.leave.infrastructure;

import com.workzenhr.modules.leave.domain.LeaveRequest;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.LeaveApprovalSummaryPort;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Leave-owned adapter for {@link LeaveApprovalSummaryPort}: turns one leave
 * request into the line the approvals inbox shows ("Asha Rao · Casual Leave",
 * "21–22 Dec 2026 · 2 days"). Missing employee/type rows degrade to the ids so
 * the inbox never loses a row it is owed a decision on.
 */
@Component
public class LeaveApprovalSummaryAdapter implements LeaveApprovalSummaryPort {

    private final LeaveRequestRepository leaveRequestRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final EmployeeDirectoryPort employeeDirectory;

    public LeaveApprovalSummaryAdapter(LeaveRequestRepository leaveRequestRepository,
                                       LeaveTypeRepository leaveTypeRepository,
                                       EmployeeDirectoryPort employeeDirectory) {
        this.leaveRequestRepository = leaveRequestRepository;
        this.leaveTypeRepository = leaveTypeRepository;
        this.employeeDirectory = employeeDirectory;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LeaveApprovalSummary> summarize(String tenantId, String leaveRequestId) {
        if (tenantId == null || leaveRequestId == null) {
            return Optional.empty();
        }
        Optional<LeaveRequest> found = leaveRequestRepository.findByIdAndTenantId(leaveRequestId, tenantId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        LeaveRequest request = found.get();

        String employeeName = request.getEmployeeId();
        if (employeeDirectory != null && request.getEmployeeId() != null) {
            Map<String, EmployeeDirectoryPort.EmployeeSummary> byId =
                    employeeDirectory.summariesById(tenantId, List.of(request.getEmployeeId()));
            EmployeeDirectoryPort.EmployeeSummary summary =
                    byId == null ? null : byId.get(request.getEmployeeId());
            if (summary != null && summary.displayName() != null && !summary.displayName().isBlank()) {
                employeeName = summary.displayName();
            }
        }

        String leaveTypeName = null;
        String leaveTypeId = request.getLeaveTypeId();
        if (leaveTypeId != null) {
            LeaveType type = leaveTypeRepository
                    .findByIdAndTenantIdAndDeletedAtIsNull(leaveTypeId, tenantId)
                    .orElse(null);
            if (type != null && type.getName() != null && !type.getName().isBlank()) {
                leaveTypeName = type.getName();
            }
        }

        BigDecimal days = request.getDays();
        return Optional.of(new LeaveApprovalSummary(
                employeeName,
                leaveTypeName,
                request.getStartDate() == null ? null : request.getStartDate().toString(),
                request.getEndDate() == null ? null : request.getEndDate().toString(),
                days == null ? null : days.stripTrailingZeros().toPlainString()));
    }
}
