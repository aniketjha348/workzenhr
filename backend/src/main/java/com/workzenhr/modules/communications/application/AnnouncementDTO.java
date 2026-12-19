package com.workzenhr.modules.communications.application;

import java.time.Instant;
import java.util.List;

/**
 * Mirrors TS {@code AnnouncementDTO} (types.ts), extended for engagement depth:
 * scheduling, read receipts (read vs acknowledged) and the attachment /
 * comment / reaction surface.
 */
public record AnnouncementDTO(
        String id,
        String title,
        String body,
        String audience,
        String departmentId,
        String priority,
        boolean pinned,
        String publishedBy,
        String publishedByName,
        Instant publishedAt,
        String expiresAt,
        long ackCount,
        boolean ackedByMe,
        Instant scheduledAt,
        long readCount,
        boolean readByMe,
        List<AnnouncementAttachmentDTO> attachments,
        long commentCount,
        List<AnnouncementReactionDTO> reactions,
        List<AudienceTargetDTO> audienceTargets) {

    public AnnouncementDTO {
        attachments = attachments == null ? List.of() : List.copyOf(attachments);
        reactions = reactions == null ? List.of() : List.copyOf(reactions);
        audienceTargets = audienceTargets == null ? List.of() : List.copyOf(audienceTargets);
    }

    /** Source-compatible constructor for callers that predate engagement depth. */
    public AnnouncementDTO(String id, String title, String body, String audience, String departmentId,
                           String priority, boolean pinned, String publishedBy, String publishedByName,
                           Instant publishedAt, String expiresAt, long ackCount, boolean ackedByMe) {
        this(id, title, body, audience, departmentId, priority, pinned, publishedBy, publishedByName,
                publishedAt, expiresAt, ackCount, ackedByMe, null, 0L, false,
                List.of(), 0L, List.of(), List.of());
    }
}
