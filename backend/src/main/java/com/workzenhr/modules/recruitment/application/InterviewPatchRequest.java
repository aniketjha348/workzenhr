package com.workzenhr.modules.recruitment.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Port of {@code InterviewPatchSchema} (feedback/rating/outcome only). */
public record InterviewPatchRequest(
        @Size(max = 4000) String feedback,
        @Min(1) @Max(5) Integer rating,
        @Pattern(regexp = "PENDING|ADVANCED|REJECTED|OFFER") String outcome) {}
