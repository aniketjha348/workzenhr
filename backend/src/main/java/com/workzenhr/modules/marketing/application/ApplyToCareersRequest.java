package com.workzenhr.modules.marketing.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body of {@code POST /api/v1/public/careers/apply}.
 * Source schema: {@code recruitment/validators/careers.schema.ts#CareersApplySchema}.
 * {@code website} is the anti-bot honeypot field (humans never fill it).
 */
public record ApplyToCareersRequest(
        @NotBlank @Size(min = 1, max = 60) String tenant,
        @NotBlank @Size(min = 1, max = 40) String jobId,
        @NotBlank @Size(min = 2, max = 120) String name,
        @NotBlank @Email @Size(max = 160) String email,
        @Size(max = 24) String phone,
        @Size(max = 2000) String coverNote,
        @Size(max = 200) String website) {
}
