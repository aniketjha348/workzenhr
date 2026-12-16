package com.workzenhr.modules.recruitment.application;

/**
 * One row of the public careers list. Note {@code department} is the department <em>name</em>
 * (or {@code null}), unlike the tenant {@code JobOpeningDTO.departmentId/departmentName} pair.
 * Deliberately excludes salary, openings count and status — only OPEN roles are published.
 */
public record PublicJobDTO(
        String id,
        String title,
        String department,
        String location,
        String employmentType,
        String workMode,
        String description,
        String postedAt) {}
