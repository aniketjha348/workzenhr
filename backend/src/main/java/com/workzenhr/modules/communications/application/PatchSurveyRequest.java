package com.workzenhr.modules.communications.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Lifecycle action on a survey: {@code close} or {@code reopen}. */
public record PatchSurveyRequest(
        @NotBlank @Pattern(regexp = "close|reopen") String action) {
}
