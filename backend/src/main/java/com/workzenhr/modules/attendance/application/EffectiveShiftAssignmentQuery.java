package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.ShiftAssignmentSourceType;

/** Optional filters + paging for the assignment list (null page = 1, null pageSize = 15). */
public record EffectiveShiftAssignmentQuery(
        ShiftAssignmentSourceType sourceType,
        String sourceId,
        String shiftId,
        Integer page,
        Integer pageSize) {
}
