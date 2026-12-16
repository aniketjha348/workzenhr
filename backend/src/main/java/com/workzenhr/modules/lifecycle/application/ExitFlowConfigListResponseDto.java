package com.workzenhr.modules.lifecycle.application;

import java.util.List;

/** Exit-flow configs ordered exitType/name. */
public record ExitFlowConfigListResponseDto(List<ExitFlowConfigDto> rows) {
}
