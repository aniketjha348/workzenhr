package com.workzenhr.modules.performance.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * One configurable appraisal question (issue #113 template builder).
 * {@code type} is {@code RATING} (scored on the template's rating scale) or
 * {@code TEXT} (free comment, unscored); {@code weight} is the question's
 * contribution to the weighted template score (0–100); {@code maxScore}
 * overrides the template scale for a single question.
 */
public record TemplateQuestionDTO(
        @NotBlank @Size(max = 60) String key,
        @NotBlank @Size(max = 160) String label,
        @Pattern(regexp = "RATING|TEXT", message = "type must be RATING or TEXT") String type,
        @Min(0) @Max(100) Integer weight,
        @Min(1) @Max(10) Integer maxScore
) {
}
