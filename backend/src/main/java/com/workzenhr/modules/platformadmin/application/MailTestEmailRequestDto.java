package com.workzenhr.modules.platformadmin.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request body for {@code POST /api/v1/platform/mail/test-email}. */
public record MailTestEmailRequestDto(
        @NotBlank @Email @Size(max = 120) String to) {
}
