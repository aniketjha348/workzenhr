package com.workzenhr.modules.leave.application;

import com.workzenhr.modules.leave.domain.LeaveRequest;
import com.workzenhr.modules.leave.domain.LeaveType;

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
        List<LeaveRequestDTO> rows = new ArrayList<>();
        if (requests != null) {
            for (LeaveRequest request : requests) {
                if (request != null) {
                    rows.add(toDTO(request));
                }
            }
        }
        return rows;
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
                r.getHalfDay());
    }
}
