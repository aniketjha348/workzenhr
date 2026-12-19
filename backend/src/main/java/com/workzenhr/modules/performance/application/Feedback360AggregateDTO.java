package com.workzenhr.modules.performance.application;

import java.util.List;

/**
 * Aggregated 360 result for one participant (issue #113). Below the anonymity
 * threshold {@code aggregateVisible} is false and every rating/comment list
 * is empty — only the response count and threshold are returned
 * (acceptance criterion 2).
 */
public record Feedback360AggregateDTO(
        String participantId,
        String employeeName,
        int responseCount,
        int pendingCount,
        int threshold,
        boolean aggregateVisible,
        Double averageRating,
        List<FeedbackRelationSummaryDTO> byRelation,
        List<FeedbackCommentDTO> comments,
        String note
) {
}
