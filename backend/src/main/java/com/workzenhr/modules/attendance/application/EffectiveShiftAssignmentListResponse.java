package com.workzenhr.modules.attendance.application;

import java.util.List;

/** Assignment list payload: page slice plus paging facts. */
public record EffectiveShiftAssignmentListResponse(
        List<EffectiveShiftAssignmentDTO> rows, long total, int page, int pageSize) {
}
