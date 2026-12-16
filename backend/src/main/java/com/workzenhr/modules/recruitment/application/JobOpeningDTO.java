package com.workzenhr.modules.recruitment.application;

import java.util.Map;

/**
 * Port of {@code JobOpeningDTO} in {@code types.ts}. {@code postedAt} stays an ISO-8601 string to
 * preserve the TS contract. {@code candidateCounts}/{@code totalCandidates} are only populated on
 * the list endpoint (absent/null on single-job responses, as in TS where they are optional).
 */
public record JobOpeningDTO(
        String id,
        String title,
        String departmentId,
        String departmentName,
        String location,
        String employmentType,
        String workMode,
        int openings,
        Integer minSalary,
        Integer maxSalary,
        String description,
        String status,
        String postedAt,
        Map<String, Long> candidateCounts,
        Long totalCandidates) {}
