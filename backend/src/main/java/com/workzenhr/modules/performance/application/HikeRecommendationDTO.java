package com.workzenhr.modules.performance.application;

/**
 * Hike recommendation for one participant (issue #113): the final (or best
 * available) rating mapped onto a hike band. The UI prefills the payroll
 * salary-revision dialog from this; the performance module never writes
 * compensation itself.
 */
public record HikeRecommendationDTO(
        String participantId,
        String employeeId,
        String employeeName,
        Double finalRating,
        Integer recommendedPct,
        String bandLabel
) {
}
