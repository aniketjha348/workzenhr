package com.workzenhr.modules.communications.application;

/** TS createAnnouncement return shape: {@code { announcement, notified }}. */
public record AnnouncementCreateResponse(
        AnnouncementDTO announcement,
        long notified) {
}
