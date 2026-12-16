package com.workzenhr.platform.tenant;

/** One tenant-wide in-app announcement push. */
public record BroadcastNotification(
        String tenantId,
        String title,
        String body,
        String kind,
        String link,
        String excludeUserId) {
}
