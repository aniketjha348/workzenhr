package com.workzenhr.modules.performance.application;

/**
 * One participant row of a cycle detail (issue #113). Fields are masked per
 * caller: the employee never sees the manager rating/comment, calibrated
 * rating or final rating before the manager shares; the reviewer sees the
 * self assessment and their own manager fields.
 *
 * <p>The {@code can*} flags describe the action available to the caller on
 * this row in the cycle's current stage (stage-locked wizard).
 */
public record CycleParticipantDTO(
        String id,
        String employeeId,
        String employeeName,
        String reviewerId,
        String reviewerName,
        String stage,
        Integer potentialRating,
        Double selfRating,
        String selfComment,
        Double managerRating,
        String managerComment,
        Double calibratedRating,
        Double finalRating,
        String sharedAt,
        String acknowledgedAt,
        boolean canSubmitSelf,
        boolean canSubmitManager,
        boolean canCalibrate,
        boolean canShare,
        boolean canAcknowledge
) {
}
