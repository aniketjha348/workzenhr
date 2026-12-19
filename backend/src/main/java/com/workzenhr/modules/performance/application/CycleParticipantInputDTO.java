package com.workzenhr.modules.performance.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** One employee (and optional manager reviewer) invited into a cycle. */
public record CycleParticipantInputDTO(
        @NotBlank @Size(max = 255) String employeeId,
        @Size(max = 255) String reviewerId
) {
}
