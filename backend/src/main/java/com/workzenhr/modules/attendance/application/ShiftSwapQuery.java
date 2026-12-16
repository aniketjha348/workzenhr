package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.ShiftSwapStatus;

/** Optional status filter + paging for the swap list (null page = 1, null pageSize = 15). */
public record ShiftSwapQuery(ShiftSwapStatus status, Integer page, Integer pageSize) {
}
