package com.workzenhr.modules.recruitment.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Port of {@code CareersApplySchema} ({@code validators/careers.schema.ts}). {@code tenant} is the
 * tenant <em>slug</em>. {@code website} is a honeypot: humans never see it; anything non-empty is a
 * bot and is silently dropped by the controller/service.
 */
public record CareersApplyRequest(
        @NotBlank @Size(min = 1, max = 60) String tenant,
        @NotBlank @Size(min = 1, max = 40) String jobId,
        @NotBlank @Size(min = 2, max = 120) String name,
        @NotBlank @Email @Size(max = 160) String email,
        @Size(max = 24) String phone,
        @Size(max = 2000) String coverNote,
        @Size(max = 200) String website) {}
