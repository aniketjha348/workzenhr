package com.workzenhr.modules.performance.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * One invited 360 rater (issue #113): who rates, their relation to the
 * participant ({@code SELF|PEER|REPORTEE|MANAGER}) and whether the response
 * is anonymous (default true).
 */
public record FeedbackRaterInputDTO(
        @NotBlank @Size(max = 255) String raterEmployeeId,
        @NotBlank @Pattern(regexp = "SELF|PEER|REPORTEE|MANAGER",
                message = "relation must be SELF, PEER, REPORTEE or MANAGER") String relation,
        Boolean anonymous
) {
}
