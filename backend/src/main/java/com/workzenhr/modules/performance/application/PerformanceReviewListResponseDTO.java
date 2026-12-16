package com.workzenhr.modules.performance.application;

import java.util.List;

/** Port of the paginated list shape returned by GET /performance/reviews. */
public record PerformanceReviewListResponseDTO(
        List<PerformanceReviewDTO> rows,
        long total,
        int page,
        int pageSize
) {
}
