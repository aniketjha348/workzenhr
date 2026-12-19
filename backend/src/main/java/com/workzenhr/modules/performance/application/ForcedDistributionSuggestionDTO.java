package com.workzenhr.modules.performance.application;

import java.util.List;

/**
 * Forced-distribution preview (issue #113): suggested calibrated ratings by
 * rank, never persisted automatically. HR applies them per row through the
 * calibration action.
 */
public record ForcedDistributionSuggestionDTO(
        List<ForcedDistributionRowDTO> rows,
        String note
) {
}
