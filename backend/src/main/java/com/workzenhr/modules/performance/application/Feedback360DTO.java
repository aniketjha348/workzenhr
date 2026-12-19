package com.workzenhr.modules.performance.application;

import java.util.List;
import java.util.Map;

/**
 * A 360 request/response row (issue #113). The rater identity is nulled for
 * anonymous responses whenever the caller is not the rater themselves.
 * {@code questions} carries the template's RATING questions for the rater's
 * inbox (empty elsewhere) so the response form knows the exact keys and max
 * scores the backend will validate.
 */
public record Feedback360DTO(
        String id,
        String participantId,
        String revieweeEmployeeId,
        String revieweeName,
        String raterEmployeeId,
        String raterName,
        String relation,
        boolean anonymous,
        String status,
        Map<String, Integer> ratings,
        String comment,
        String submittedAt,
        List<TemplateQuestionDTO> questions
) {
}
