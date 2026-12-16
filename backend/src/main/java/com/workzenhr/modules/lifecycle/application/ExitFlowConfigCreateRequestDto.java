package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Create a per-exit-type flow. {@code clearanceSteps} is a JSON array string:
 * {@code [{"title":"IT clearance","category":"IT","offsetDays":-2,
 * "assigneeEmail":"it@x","mandatory":true,"remindBeforeDays":3}]}.
 * Category values mirror HrTask categories; offsetDays is relative to LWD.
 */
public record ExitFlowConfigCreateRequestDto(
        @NotBlank @Pattern(regexp = "RESIGNATION|TERMINATION|DECEASED|RETIREMENT|CONTRACT_END") String exitType,
        @NotBlank @Size(max = 255) String name,
        @NotBlank @Size(max = 100000) String clearanceSteps,
        Boolean isActive) {
}
