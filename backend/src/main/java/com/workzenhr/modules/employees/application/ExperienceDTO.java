package com.workzenhr.modules.employees.application;

/** Employee experience row (V15 profile section). Null endDate = current role. */
public record ExperienceDTO(
        String id,
        String employeeId,
        String employer,
        String jobTitle,
        String startDate,
        String endDate,
        String description) {
}
