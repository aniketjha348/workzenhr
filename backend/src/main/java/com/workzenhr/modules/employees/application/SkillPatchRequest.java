package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.Size;

/** Patch payload for an employee skill row (V15); null means no change. */
public record SkillPatchRequest(
        @Size(max = 80) String skillName,
        @Size(max = 32) String proficiency) {
}
