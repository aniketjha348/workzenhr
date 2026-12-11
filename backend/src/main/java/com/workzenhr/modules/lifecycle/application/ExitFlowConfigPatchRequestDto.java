package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Patch an exit-flow config (all fields optional; non-null applies). */
public record ExitFlowConfigPatchRequestDto(
        @Pattern(regexp = "RESIGNATION|TERMINATION|DECEASED|RETIREMENT|CONTRACT_END") String exitType,
        @Size(max = 255) String name,
        @Size(max = 100000) String clearanceSteps,
        Boolean isActive) {
}
