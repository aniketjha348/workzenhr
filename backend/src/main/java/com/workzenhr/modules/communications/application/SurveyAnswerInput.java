package com.workzenhr.modules.communications.application;

import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * One answer: {@code numberValue} for NPS/RATING, {@code textValue} for TEXT,
 * {@code optionIds} for SINGLE_CHOICE / MULTI_CHOICE.
 */
public record SurveyAnswerInput(
        String questionId,
        Integer numberValue,
        @Size(max = 2000) String textValue,
        List<String> optionIds) {
}
