package com.workzenhr.modules.communications.application;

import java.time.Instant;

/** Comment on an announcement; moderation hides it from the member feed. */
public record AnnouncementCommentDTO(
        String id,
        String announcementId,
        String authorEmail,
        String body,
        boolean hidden,
        boolean mine,
        Instant createdAt) {
}
