package com.workzenhr.modules.attendance.application;

import java.util.List;

/** GET /attendance/corrections payload: {@code { rows, total, page, pageSize }}. */
public record CorrectionListResponse(
        List<AttendanceCorrectionDTO> rows, Long total, Integer page, Integer pageSize) {
}
