package com.workzenhr.modules.recruitment.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Port of {@code InterviewCreateSchema}. {@code scheduledAt} is an ISO datetime string; the
 * "valid datetime and strictly in the future" refines must be enforced by the service impl
 * (they are time-dependent and cannot be a static bean-validation constraint here).
 */
public record InterviewCreateRequest(
        @NotBlank @Size(min = 1) String candidateId,
        @NotBlank @Size(min = 2, max = 120) String round,
        @NotBlank @Size(min = 10) String scheduledAt,
        @NotBlank @Pattern(regexp = "VIDEO|ONSITE|PHONE") String mode,
        @NotBlank @Size(min = 2, max = 120) String interviewer,
        @Size(max = 300) String locationOrLink) {}
