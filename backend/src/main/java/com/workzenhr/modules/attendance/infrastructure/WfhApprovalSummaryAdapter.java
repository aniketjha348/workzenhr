package com.workzenhr.modules.attendance.infrastructure;

import com.workzenhr.modules.attendance.domain.WfhRequest;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.WfhApprovalSummaryPort;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Attendance-owned adapter for {@link WfhApprovalSummaryPort}: enriches the
 * approvals inbox row for {@code WFH_REQUEST} with employee display name and
 * date range. Employee names come from the optional directory port; a missing
 * name or a lookup failure degrades to the generic inbox text, never an error.
 */
@Component
@Transactional(readOnly = true)
public class WfhApprovalSummaryAdapter implements WfhApprovalSummaryPort {

    private final WfhRequestRepository requestRepository;
    private final ObjectProvider<EmployeeDirectoryPort> directoryProvider;

    public WfhApprovalSummaryAdapter(WfhRequestRepository requestRepository,
                                     ObjectProvider<EmployeeDirectoryPort> directoryProvider) {
        this.requestRepository = requestRepository;
        this.directoryProvider = directoryProvider;
    }

    @Override
    public Optional<WfhApprovalSummary> summarize(String tenantId, String requestId) {
        if (tenantId == null || requestId == null) {
            return Optional.empty();
        }
        WfhRequest request = requestRepository.findByIdAndTenantId(requestId, tenantId).orElse(null);
        if (request == null) {
            return Optional.empty();
        }
        String employeeName = null;
        EmployeeDirectoryPort directory = directoryProvider == null ? null : directoryProvider.getIfAvailable();
        if (directory != null && request.getEmployeeId() != null) {
            try {
                EmployeeDirectoryPort.EmployeeSummary summary = directory
                        .summariesById(tenantId, java.util.List.of(request.getEmployeeId()))
                        .get(request.getEmployeeId());
                employeeName = summary == null ? null : summary.displayName();
            } catch (RuntimeException ignored) {
                employeeName = null;
            }
        }
        return Optional.of(new WfhApprovalSummary(
                employeeName,
                request.getStartDate(),
                request.getEndDate(),
                request.getDays(),
                request.isHalfDay(),
                request.getStatus() == null ? null : request.getStatus().name()));
    }
}
