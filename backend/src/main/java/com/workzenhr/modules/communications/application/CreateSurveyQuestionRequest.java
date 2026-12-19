package com.workzenhr.modules.communications.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/** One question of a new survey (type rules are enforced by the service). */
public record CreateSurveyQuestionRequest(
        @NotBlank @Size(max = 500) String prompt,
        @NotBlank @Pattern(regexp = "NPS|RATING|TEXT|SINGLE_CHOICE|MULTI_CHOICE") String type,
        Boolean required,
        Integer scaleMin,
        Integer scaleMax,
        @Size(max = 10) List<@NotBlank @Size(max = 160) String> options) {
}
