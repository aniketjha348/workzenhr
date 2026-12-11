package com.workzenhr.modules.lifecycle.application;

import java.util.List;

/** {@code { rows }} returned by GET /lifecycle/exits (exit-query.service.server.ts). */
public record ExitListResponseDto(List<ExitRecordDto> rows) {
}
