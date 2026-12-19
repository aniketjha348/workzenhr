package com.workzenhr.modules.communications.application;

import java.time.Instant;
import java.util.List;

/** Tenant-scoped employee social feed post with reaction summary. */
public record FeedPostDTO(
        String id,
        String authorEmail,
        String authorName,
        String body,
        Instant createdAt,
        List<AnnouncementReactionDTO> reactions) {

    public FeedPostDTO {
        reactions = reactions == null ? List.of() : List.copyOf(reactions);
    }
}
