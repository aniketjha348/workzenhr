package com.workzenhr.modules.communications.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Mirrors {@code AnnouncementCreateSchema} (validators/announcement.schema.ts):
 * title 1-140, body 1-4000, audience ALL|DEPARTMENT, priority NORMAL|HIGH|URGENT,
 * expiresAt YYYY-MM-DD. Cross-field rule (DEPARTMENT audience requires
 * departmentId) is enforced by the service implementation, as in TS.
 */
public record CreateAnnouncementRequest(
        @NotBlank @Size(max = 140) String title,
        @NotBlank @Size(max = 4000) String body,
        @Pattern(regexp = "ALL|DEPARTMENT") String audience,
        @Size(max = 64) String departmentId,
        @Pattern(regexp = "NORMAL|HIGH|URGENT") String priority,
        Boolean pinned,
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String expiresAt) {
}
