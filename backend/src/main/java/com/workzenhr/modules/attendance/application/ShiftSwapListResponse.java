package com.workzenhr.modules.attendance.application;

import java.util.List;

/** Swap list payload: page slice plus paging facts. */
public record ShiftSwapListResponse(List<ShiftSwapDTO> rows, long total, int page, int pageSize) {
}
