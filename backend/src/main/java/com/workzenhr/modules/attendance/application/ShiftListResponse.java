package com.workzenhr.modules.attendance.application;

import java.util.List;

/** GET /attendance/shifts payload: {@code { rows, roster }}. */
public record ShiftListResponse(List<ShiftDTO> rows, ShiftRoster roster) {
}
