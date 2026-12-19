package com.workzenhr.modules.communications.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/**
 * Create a survey. For ENPS the questions list may be empty (the service adds
 * the standard 0-10 likelihood question); PULSE requires at least one.
 */
public record CreateSurveyRequest(
        @NotBlank @Size(max = 160) String title,
        @Size(max = 2000) String description,
        @Pattern(regexp = "ENPS|PULSE") String kind,
        Boolean anonymous,
        Integer anonymityThreshold,
        Instant closesAt,
        @Valid @Size(max = 20) List<CreateSurveyQuestionRequest> questions) {
}
