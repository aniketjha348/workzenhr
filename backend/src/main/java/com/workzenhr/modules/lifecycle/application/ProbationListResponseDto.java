package com.workzenhr.modules.lifecycle.application;

import java.util.List;

/** {@code { rows }} returned by GET /lifecycle/probation. */
public record ProbationListResponseDto(List<ProbationDto> rows) {
}
