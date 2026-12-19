package com.workzenhr.modules.communications.application;

import java.util.List;

/** One survey question with its choice options. */
public record SurveyQuestionDTO(
        String id,
        String prompt,
        String type,
        int position,
        boolean required,
        Integer scaleMin,
        Integer scaleMax,
        List<SurveyOptionDTO> options) {

    public SurveyQuestionDTO {
        options = options == null ? List.of() : List.copyOf(options);
    }
}
