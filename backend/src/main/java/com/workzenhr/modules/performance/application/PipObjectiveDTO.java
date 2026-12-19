package com.workzenhr.modules.performance.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * One PIP objective (issue #113): what must improve, the success measure
 * and its state ({@code OPEN|MET|NOT_MET}).
 */
public record PipObjectiveDTO(
        @NotBlank @Size(max = 160) String title,
        @Size(max = 500) String target,
        @Pattern(regexp = "OPEN|MET|NOT_MET") String status
) {
}
