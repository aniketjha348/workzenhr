package com.workzenhr.modules.marketing.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body of {@code POST /api/v1/public/demo-request}.
 * Source schema: {@code platform-admin/validators/demo-request.schema.ts#PublicDemoRequestSchema}
 * (companySize/message are optional and nullable there; {@code website} is the
 * anti-bot honeypot field).
 */
public record SubmitDemoRequestRequest(
        @NotBlank @Size(min = 2, max = 80) String name,
        @NotBlank @Email @Size(max = 120) String email,
        @NotBlank @Size(min = 2, max = 120) String company,
        @Size(max = 40) String companySize,
        @Size(max = 2000) String message,
        @Size(max = 200) String website) {
}
