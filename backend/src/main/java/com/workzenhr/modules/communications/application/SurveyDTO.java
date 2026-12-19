package com.workzenhr.modules.communications.application;

import java.time.Instant;
import java.util.List;

/** Survey as shown in the feed: questions plus participation state, never identities. */
public record SurveyDTO(
        String id,
        String title,
        String description,
        String kind,
        String status,
        boolean anonymous,
        int anonymityThreshold,
        Instant closesAt,
        Instant createdAt,
        String createdByEmail,
        List<SurveyQuestionDTO> questions,
        long responseCount,
        boolean respondedByMe) {

    public SurveyDTO {
        questions = questions == null ? List.of() : List.copyOf(questions);
    }
}
