package com.workzenhr.modules.performance.application;

import java.util.List;

/**
 * HR-only calibration surface (issue #113): participant rows, the rating
 * distribution and the nine-box matrix. Requires
 * {@code performance:manage_cycles}.
 */
public record CalibrationViewDTO(
        String cycleId,
        String cycleName,
        String stage,
        int participantCount,
        List<CalibrationRowDTO> rows,
        List<RatingBucketDTO> distribution,
        List<NineBoxCellDTO> nineBox
) {
}
