package com.workzenhr.modules.communications.application;

import java.util.List;

/** Per-question results: numeric average, option counts and anonymous text answers. */
public record SurveyQuestionResultDTO(
        String questionId,
        String prompt,
        String type,
        long answerCount,
        Double average,
        List<SurveyOptionResultDTO> options,
        List<String> textAnswers) {

    public SurveyQuestionResultDTO {
        options = options == null ? List.of() : List.copyOf(options);
        textAnswers = textAnswers == null ? List.of() : List.copyOf(textAnswers);
    }
}
