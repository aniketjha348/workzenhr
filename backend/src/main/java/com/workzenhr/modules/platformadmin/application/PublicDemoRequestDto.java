package com.workzenhr.modules.platformadmin.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Port of {@code PublicDemoRequestSchema} ({@code validators/demo-request.schema.ts}).
 * {@code website} is a honeypot field: humans never see it; non-empty means bot.
 */
public record PublicDemoRequestDto(
        @NotBlank @Size(min = 2, max = 80) String name,
        @NotBlank @Email @Size(max = 120) String email,
        @NotBlank @Size(min = 2, max = 120) String company,
        @Size(max = 40) String companySize,
        @Size(max = 2000) String message,
        @Size(max = 200) String website) {
}
