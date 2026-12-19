package com.workzenhr.modules.communications.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Answers to submit for one survey; the service validates them per question. */
public record SubmitSurveyResponseRequest(
        @NotEmpty @Valid @Size(max = 20) List<SurveyAnswerInput> answers) {
}
