package com.workzenhr.modules.performance.application;

import java.util.List;

/** Port of the paginated list shape returned by GET /performance/goals. */
public record GoalListResponseDTO(
        List<GoalDTO> rows,
        long total,
        int page,
        int pageSize
) {
}
