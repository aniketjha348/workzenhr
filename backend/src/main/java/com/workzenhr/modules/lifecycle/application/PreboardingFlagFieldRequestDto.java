package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** HR flags one submitted field for correction (field-review). */
public record PreboardingFlagFieldRequestDto(
        @NotBlank @Size(max = 64) String fieldName,
        @NotBlank @Size(max = 1000) String comment) {
}
