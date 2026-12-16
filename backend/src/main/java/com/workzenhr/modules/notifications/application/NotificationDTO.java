package com.workzenhr.modules.notifications.application;

import java.time.Instant;

/** Mirrors TS {@code NotificationDTO} in {@code modules/notifications/types.ts}. */
public record NotificationDTO(
        String id,
        String title,
        String body,
        String kind,
        String link,
        Instant readAt,
        Instant createdAt
) {
}
