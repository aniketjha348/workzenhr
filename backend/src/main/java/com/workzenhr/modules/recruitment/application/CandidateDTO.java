package com.workzenhr.modules.recruitment.application;

/** Port of {@code CandidateDTO} in {@code types.ts} (ISO-8601 strings for timestamps). */
public record CandidateDTO(
        String id,
        String jobOpeningId,
        String jobTitle,
        String name,
        String email,
        String phone,
        String source,
        String stage,
        Integer rating,
        String summary,
        String notes,
        String appliedAt,
        String updatedAt,
        String tags,
        boolean talentPool,
        String resumeDocumentId) {}
