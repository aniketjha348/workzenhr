package com.workzenhr.modules.leave.application;

import java.util.List;

/** GET /api/v1/tenant/leave/requests payload: {@code { rows, total, page, pageSize }}. */
public record LeaveRequestListResponse(
        List<LeaveRequestDTO> rows,
        Long total,
        Integer page,
        Integer pageSize) {
}
