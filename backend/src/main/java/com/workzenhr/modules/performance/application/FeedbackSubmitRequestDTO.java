package com.workzenhr.modules.performance.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.util.Map;

/**
 * A rater's 360 response (issue #113): numeric scores keyed by the template's
 * RATING question keys, plus one optional comment.
 */
public record FeedbackSubmitRequestDTO(
        Map<String, @Min(1) @Max(10) Integer> ratings,
        @Size(max = 2000) String comment
) {
}
