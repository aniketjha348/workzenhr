package com.workzenhr.modules.recruitment.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Port of {@code CandidateCreateSchema} ({@code validators/candidate.schema.ts}). */
public record CandidateCreateRequest(
        @NotBlank @Size(min = 1) String jobOpeningId,
        @NotBlank @Size(min = 2, max = 120) String name,
        @NotBlank @Email @Size(max = 160) String email,
        @Size(max = 24) String phone,
        @Size(max = 40) String source,
        @Size(max = 2000) String summary,
        @Size(max = 1000) String tags) {}
