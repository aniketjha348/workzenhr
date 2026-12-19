package com.workzenhr.modules.communications.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/**
 * Mirrors {@code AnnouncementPatchSchema}: pin/unpin, and (this port) reschedule
 * or replace a custom audience. Every field is optional; null leaves the stored
 * value unchanged.
 */
public record PatchAnnouncementRequest(
        Boolean pinned,
        Instant scheduledAt,
        @Valid @Size(max = 20) List<AudienceTargetInput> audienceTargets) {

    /** Source-compatible constructor for callers that only toggle the pin. */
    public PatchAnnouncementRequest(Boolean pinned) {
        this(pinned, null, null);
    }
}
