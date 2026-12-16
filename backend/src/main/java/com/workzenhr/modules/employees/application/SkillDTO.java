package com.workzenhr.modules.employees.application;

/** Employee skill row (V15 profile section). */
public record SkillDTO(
        String id,
        String employeeId,
        String skillName,
        String proficiency) {
}
