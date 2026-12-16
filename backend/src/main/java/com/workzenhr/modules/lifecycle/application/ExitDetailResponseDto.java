package com.workzenhr.modules.lifecycle.application;

import java.util.List;

/**
 * {@code { exit, tasks, preview }} returned by GET /lifecycle/exits/{id}
 * (ui/exit-types.ts {@code ExitDetailResponse}).
 */
public record ExitDetailResponseDto(
        ExitRecordDto exit,
        List<HrTaskDto> tasks,
        ExitPreviewDto preview) {
}
