package com.workzenhr.modules.leave.application;

import java.util.List;

/** GET /api/v1/tenant/leave/types payload: {@code { rows }}. */
public record LeaveTypeListResponse(List<LeaveTypeDTO> rows) {
}
