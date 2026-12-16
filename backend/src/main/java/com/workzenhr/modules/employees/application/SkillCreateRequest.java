package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Create payload for an employee skill row (V15 profile section).
 * {@code proficiency} (optional) is validated by the service against
 * BEGINNER | INTERMEDIATE | ADVANCED | EXPERT.
 */
public record SkillCreateRequest(
        @NotBlank @Size(max = 80) String skillName,
        @Size(max = 32) String proficiency) {
}
