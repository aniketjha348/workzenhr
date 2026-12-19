package com.workzenhr.modules.communications.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * One custom-audience target supplied by a client: a kind of org row
 * ({@code DEPARTMENT | LOCATION | DESIGNATION}) and its id. The same shape is
 * reused by announcements and polls.
 */
public record AudienceTargetInput(
        @NotBlank @Pattern(regexp = "DEPARTMENT|LOCATION|DESIGNATION") String targetType,
        @NotBlank @Size(max = 64) String targetId) {
}
