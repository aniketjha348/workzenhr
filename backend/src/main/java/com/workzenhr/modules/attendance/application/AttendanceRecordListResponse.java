package com.workzenhr.modules.attendance.application;

import java.util.List;

/** GET /attendance payload: {@code { rows, total, page, pageSize }}. */
public record AttendanceRecordListResponse(
        List<AttendanceRecordDTO> rows, Long total, Integer page, Integer pageSize) {
}
