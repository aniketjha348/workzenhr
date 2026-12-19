package com.workzenhr.modules.performance.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/** Multi-rater selection for one participant (issue #113). */
public record FeedbackRequestCreateDTO(
        @NotEmpty List<@Valid FeedbackRaterInputDTO> raters
) {
}
