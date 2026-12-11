package com.workzenhr.modules.billing.application;

import java.util.List;

/** Public catalog return shape: {@code { rows }} (active plans only). */
public record PublicPlanListResponseDTO(List<PlanDTO> rows) {
}
