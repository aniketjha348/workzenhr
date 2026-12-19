package com.workzenhr.modules.performance.application;

/** One suggested calibration for a participant (forced-distribution preview). */
public record ForcedDistributionRowDTO(
        String participantId,
        String employeeName,
        Double currentRating,
        Double suggestedRating
) {
}
