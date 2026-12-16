package com.workzenhr.modules.notifications.application;

/** Mirrors TS {@code notifyPermissionHolders(opts)} in notification-delivery.server.ts. */
public record NotifyPermissionHoldersRequest(
        String tenantId,
        String permission,
        String title,
        String body,
        String kind,
        String link,
        String excludeUserId
) {
}
