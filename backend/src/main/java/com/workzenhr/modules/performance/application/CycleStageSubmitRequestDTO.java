package com.workzenhr.modules.performance.application;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * One stage-locked wizard action (issue #113):
 * {@code submit_self | submit_manager | calibrate | share | acknowledge}.
 * {@code participantId} is required when the caller can act on more than one
 * row (a reviewer with several reports); self/acknowledge actions resolve the
 * participant from the caller's own employee profile when omitted.
 */
public record CycleStageSubmitRequestDTO(
        @Pattern(regexp = "submit_self|submit_manager|calibrate|share|acknowledge",
                message = "Unknown cycle action") String action,
        @Size(max = 255) String participantId,
        @DecimalMin("1") @DecimalMax("5") Double rating,
        @Size(max = 2000) String comment,
        @Min(1) @Max(3) Integer potentialRating
) {
}
