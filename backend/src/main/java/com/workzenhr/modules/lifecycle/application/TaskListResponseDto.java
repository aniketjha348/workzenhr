package com.workzenhr.modules.lifecycle.application;

import java.util.List;

/** {@code { rows, total, page, pageSize }} returned by GET /lifecycle/tasks. */
public record TaskListResponseDto(
        List<HrTaskDto> rows,
        Long total,
        Integer page,
        Integer pageSize) {
}
