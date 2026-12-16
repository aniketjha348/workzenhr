package com.workzenhr.modules.communications.application;

import java.time.Instant;

/** Mirrors TS {@code AnnouncementDTO} (types.ts). */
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
        boolean ackedByMe) {
}
