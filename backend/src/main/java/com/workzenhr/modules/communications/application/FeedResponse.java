package com.workzenhr.modules.communications.application;

import java.util.List;

/** Unified engagement home feed: greetings + pinned announcements + social posts. */
public record FeedResponse(
        List<FeedPostDTO> posts,
        List<AnnouncementDTO> pinnedAnnouncements,
        List<FeedGreetingDTO> greetings,
        boolean greetingsEnabled,
        int page,
        int pageSize,
        long total) {

    public FeedResponse {
        posts = posts == null ? List.of() : List.copyOf(posts);
        pinnedAnnouncements = pinnedAnnouncements == null ? List.of() : List.copyOf(pinnedAnnouncements);
        greetings = greetings == null ? List.of() : List.copyOf(greetings);
    }
}
