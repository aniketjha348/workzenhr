package com.workzenhr.modules.lifecycle.application;

import java.util.List;

/** {@code { rows }} returned by GET /lifecycle/templates. */
public record TemplateListResponseDto(List<HrTaskTemplateDto> rows) {
}
