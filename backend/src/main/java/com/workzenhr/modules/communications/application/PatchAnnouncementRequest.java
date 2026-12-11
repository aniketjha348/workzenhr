package com.workzenhr.modules.communications.application;

/** Mirrors {@code AnnouncementPatchSchema} - pin/unpin only. */
public record PatchAnnouncementRequest(
        Boolean pinned) {
}
