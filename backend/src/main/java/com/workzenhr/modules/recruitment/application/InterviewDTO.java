package com.workzenhr.modules.recruitment.application;

/** Port of {@code InterviewDTO} in {@code types.ts} (ISO-8601 string for {@code scheduledAt}). */
public record InterviewDTO(
        String id,
        String candidateId,
        String candidateName,
        String jobTitle,
        String round,
        String scheduledAt,
        String mode,
        String interviewer,
        String locationOrLink,
        String feedback,
        Integer rating,
        String outcome) {}
