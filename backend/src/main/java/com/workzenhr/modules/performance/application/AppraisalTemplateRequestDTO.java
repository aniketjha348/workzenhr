package com.workzenhr.modules.performance.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Create/patch body for the appraisal template builder (issue #113).
 * Every field is optional on patch; the service requires the mandatory ones
 * on create.
 */
public record AppraisalTemplateRequestDTO(
        @Size(min = 2, max = 120) String name,
        @Size(max = 1000) String description,
        List<@Valid TemplateQuestionDTO> questions,
        @Min(1) @Max(10) Integer ratingScaleMax,
        @Pattern(regexp = "ACTIVE|ARCHIVED") String status
) {
}
