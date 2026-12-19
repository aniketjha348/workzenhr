package com.workzenhr.modules.leave.application;

import com.workzenhr.modules.leave.domain.LeaveRequest;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.platform.tenant.EmployeeProfilePort;
import java.util.Map;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link LeaveRequest} → {@link LeaveRequestDTO} mapping, extracted from
 * {@link LeaveRequestServiceImpl} without behaviour change (employee
 * name/code stay null — the employees-module join is deferred, see the
 * facade class docs).
 */
final class LeaveRequestDtoMapper {

    private LeaveRequestDtoMapper() {
    }

    /** Map a page's rows, skipping null entries (null page content = no rows), as the facade loop did. */
    static List<LeaveRequestDTO> toDTOs(List<LeaveRequest> requests) {
        return toDTOs(requests, Map.of());
    }

    /**
     * Map a page's rows with employees-module profile enrichment: the page
     * gets real employee names/codes from one batched directory lookup.
     */
    static List<LeaveRequestDTO> toDTOs(List<LeaveRequest> requests,
                                        Map<String, EmployeeProfilePort.EmployeeProfile> profiles) {
        List<LeaveRequestDTO> rows = new ArrayList<>();
        if (requests != null) {
            for (LeaveRequest request : requests) {
                if (request != null) {
                    EmployeeProfilePort.EmployeeProfile profile = profiles == null
                            || request.getEmployeeId() == null ? null : profiles.get(request.getEmployeeId());
                    rows.add(toDTO(request, profile));
                }
            }
        }
        return rows;
    }

    static LeaveRequestDTO toDTO(LeaveRequest request, EmployeeProfilePort.EmployeeProfile profile) {
        if (profile == null) {
            return toDTO(request);
        }
        LeaveRequestDTO b = toDTO(request);
        String name = profile.displayName() == null || profile.displayName().isBlank()
                ? null : profile.displayName();
        return new LeaveRequestDTO(b.id(), b.employeeId(), name, profile.employeeCode(),
                b.leaveTypeId(), b.leaveTypeName(), b.colorKey(), b.startDate(), b.endDate(),
                b.days(), b.reason(), b.status(), b.reviewerEmail(), b.reviewNote(),
                b.reviewedAt(), b.createdAt(), b.halfDay(), b.halfDaySession(), b.documentNote());
    }

    static LeaveRequestDTO toDTO(LeaveRequest r) {
        LeaveType type = r.getLeaveType();
        return new LeaveRequestDTO(
                r.getId(),
                r.getEmployeeId(),
                null, // employeeName: employees-module join deferred (see facade class docs)
                null, // employeeCode: employees-module join deferred
                r.getLeaveTypeId() != null ? r.getLeaveTypeId() : (type == null ? null : type.getId()),
                type == null ? null : type.getName(),
                type == null ? null : type.getColorKey(),
                r.getStartDate(),
                r.getEndDate(),
                r.getDays(),
                r.getReason(),
                r.getStatus(),
                r.getReviewerEmail(),
                r.getReviewNote(),
                r.getReviewedAt(),
                r.getCreatedAt(),
                r.getHalfDay(),
                r.getHalfDaySession(),
                r.getDocumentNote());
    }
}
