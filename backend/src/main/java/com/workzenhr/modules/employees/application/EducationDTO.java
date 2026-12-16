package com.workzenhr.modules.employees.application;

/** Employee education row (V15 profile section). Dates are YYYY-MM-DD or null. */
public record EducationDTO(
        String id,
        String employeeId,
        String institution,
        String degree,
        String fieldOfStudy,
        String startDate,
        String endDate) {
}
