package com.workzenhr.modules.performance.application;

import java.util.List;

/**
 * 360 feedback flow (issue #113): multi-rater requests, a rater's own inbox,
 * response submission and threshold-gated aggregation.
 */
public interface Feedback360Service {

    List<Feedback360DTO> listMyRequests(ReviewActorContext ctx);

    List<Feedback360DTO> requestFeedback(ReviewActorContext ctx, String cycleId, String participantId,
                                         FeedbackRequestCreateDTO body);

    Feedback360DTO submitFeedback(ReviewActorContext ctx, String id, FeedbackSubmitRequestDTO body);

    Feedback360AggregateDTO aggregate(ReviewActorContext ctx, String cycleId, String participantId);
}
