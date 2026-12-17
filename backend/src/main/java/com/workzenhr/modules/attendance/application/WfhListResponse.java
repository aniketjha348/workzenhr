package com.workzenhr.modules.attendance.application;

import java.util.List;

/** WFH list payload: page slice plus paging facts. */
public record WfhListResponse(List<WfhRequestDTO> rows, long total, int page, int pageSize) {
}
