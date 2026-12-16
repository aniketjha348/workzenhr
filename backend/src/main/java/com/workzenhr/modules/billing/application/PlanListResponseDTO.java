package com.workzenhr.modules.billing.application;

import java.util.List;

/** Service/controller return shape of the TS plan list: {@code { rows, total, page, pageSize }}. */
public record PlanListResponseDTO(List<PlanDTO> rows, long total, int page, int pageSize) {
}
