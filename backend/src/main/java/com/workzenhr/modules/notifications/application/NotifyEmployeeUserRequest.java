package com.workzenhr.modules.notifications.application;

/** Mirrors TS {@code notifyEmployeeUser(opts)} in notification-delivery.server.ts. */
public record NotifyEmployeeUserRequest(
        String tenantId,
        String employeeId,
        String title,
        String body,
        String kind,
        String link,
        String excludeUserId
) {
}
