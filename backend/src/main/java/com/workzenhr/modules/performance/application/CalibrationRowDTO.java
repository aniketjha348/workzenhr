package com.workzenhr.modules.performance.application;

/**
 * One row of the HR-only calibration / 9-box view (issue #113): the manager
 * and calibrated ratings feeding the final rating, plus the potential rating
 * that places the row on the 9-box grid.
 */
public record CalibrationRowDTO(
        String participantId,
        String employeeId,
        String employeeName,
        String reviewerName,
        Double managerRating,
        Double calibratedRating,
        Double finalRating,
        Integer potentialRating
) {
}
