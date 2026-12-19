package com.workzenhr.modules.communications.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/**
 * Mirrors {@code AnnouncementCreateSchema} (validators/announcement.schema.ts):
 * title 1-140, body 1-4000, audience ALL|DEPARTMENT|CUSTOM, priority
 * NORMAL|HIGH|URGENT, expiresAt YYYY-MM-DD. Cross-field rules (DEPARTMENT
 * requires departmentId, CUSTOM requires at least one audience target) are
 * enforced by the service implementation, as in TS.
 *
 * <p>{@code scheduledAt} (optional) keeps the announcement out of the member
 * feed until due; {@code audienceTargets} is the shared custom-audience list
 * (department / location / designation ids).
 */
public record CreateAnnouncementRequest(
        @NotBlank @Size(max = 140) String title,
        @NotBlank @Size(max = 4000) String body,
        @Pattern(regexp = "ALL|DEPARTMENT|CUSTOM") String audience,
        @Size(max = 64) String departmentId,
        @Pattern(regexp = "NORMAL|HIGH|URGENT") String priority,
        Boolean pinned,
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String expiresAt,
        Instant scheduledAt,
        @Valid @Size(max = 20) List<AudienceTargetInput> audienceTargets) {

    /** Source-compatible constructor for callers that predate scheduling / custom audiences. */
    public CreateAnnouncementRequest(String title, String body, String audience, String departmentId,
                                     String priority, Boolean pinned, String expiresAt) {
        this(title, body, audience, departmentId, priority, pinned, expiresAt, null, null);
    }
}
