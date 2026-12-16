package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Invite a candidate to preboarding: mints an expiring invite token (raw
 * value returned once in the response; only its SHA-256 hash is stored).
 */
public record PreboardingInviteRequestDto(
        @Size(max = 255) String candidateRef,
        @NotBlank @Size(max = 255) String firstName,
        @Size(max = 255) String lastName,
        @Email @Size(max = 255) String email,
        @Size(max = 64) String phone,
        @Email @Size(max = 255) String hrPartner,
        @Min(1) @Max(30) Integer expiresInDays) {
}
