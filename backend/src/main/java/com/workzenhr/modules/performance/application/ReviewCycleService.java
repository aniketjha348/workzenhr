package com.workzenhr.modules.performance.application;

import java.util.List;

/**
 * Review cycle engine (issue #113): cycle dashboard, stage-locked participant
 * wizard, calibration/9-box view, forced-distribution preview and hike
 * recommendations.
 */
public interface ReviewCycleService {

    List<ReviewCycleDTO> listCycles(ReviewActorContext ctx);

    ReviewCycleDetailDTO createCycle(ReviewActorContext ctx, ReviewCycleCreateRequestDTO body);

    ReviewCycleDetailDTO getCycle(ReviewActorContext ctx, String id);

    ReviewCycleDetailDTO addParticipant(ReviewActorContext ctx, String id, CycleParticipantInputDTO body);

    ReviewCycleDetailDTO advanceCycle(ReviewActorContext ctx, String id);

    ReviewCycleDetailDTO submitStage(ReviewActorContext ctx, String id, CycleStageSubmitRequestDTO body);

    CalibrationViewDTO getCalibration(ReviewActorContext ctx, String id);

    ForcedDistributionSuggestionDTO previewForcedDistribution(ReviewActorContext ctx, String id,
                                                              ForcedDistributionRequestDTO body);

    List<HikeRecommendationDTO> hikeRecommendations(ReviewActorContext ctx, String id);
}
