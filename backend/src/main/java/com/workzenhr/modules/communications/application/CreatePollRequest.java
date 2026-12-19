package com.workzenhr.modules.communications.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/**
 * Mirrors {@code PollCreateSchema} (validators/poll.schema.ts): question
 * 5-160, 2-6 unique options, audience ALL|DEPARTMENT|CUSTOM. Cross-field rules
 * (DEPARTMENT requires departmentId, CUSTOM requires at least one audience
 * target, unique options case-insensitively, closesAt in the future within
 * 30 days) are enforced by the service implementation, as in TS.
 */
public record CreatePollRequest(
        @NotBlank @Size(min = 5, max = 160) String question,
        @Size(max = 500) String description,
        @NotEmpty @Size(min = 2, max = 6) List<@NotBlank @Size(max = 80) String> options,
        @Pattern(regexp = "ALL|DEPARTMENT|CUSTOM") String audience,
        @Size(max = 64) String departmentId,
        Boolean anonymous,
        Instant closesAt,
        @Valid @Size(max = 20) List<AudienceTargetInput> audienceTargets) {

    /** Source-compatible constructor for callers that predate custom audiences. */
    public CreatePollRequest(String question, String description, List<String> options,
                              String audience, String departmentId, Boolean anonymous, Instant closesAt) {
        this(question, description, options, audience, departmentId, anonymous, closesAt, null);
    }
}
