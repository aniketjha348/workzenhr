package com.workzenhr.modules.communications.application;

/** Aggregated emoji reaction on an announcement, with the caller's own flag. */
public record AnnouncementReactionDTO(
        String emoji,
        long count,
        boolean reactedByMe) {
}
