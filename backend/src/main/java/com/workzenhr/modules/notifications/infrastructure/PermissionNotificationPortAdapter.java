package com.workzenhr.modules.notifications.infrastructure;

import com.workzenhr.modules.notifications.application.NotificationDeliveryService;
import com.workzenhr.modules.notifications.application.NotifyPermissionHoldersRequest;
import com.workzenhr.platform.tenant.PermissionNotification;
import com.workzenhr.platform.tenant.PermissionNotificationPort;
import org.springframework.stereotype.Component;

/**
 * Notifications-owned adapter for {@link PermissionNotificationPort}:
 * forwards to the module's resolved-holder delivery path, so permission
 * tables, custom-role grants, preference muting and after-commit SSE stay in
 * one place. A delivery failure is logged by the caller's guard, never
 * propagated as a business error.
 */
@Component
public class PermissionNotificationPortAdapter implements PermissionNotificationPort {

    private final NotificationDeliveryService notificationDeliveryService;

    public PermissionNotificationPortAdapter(NotificationDeliveryService notificationDeliveryService) {
        this.notificationDeliveryService = notificationDeliveryService;
    }

    @Override
    public void notifyPermissionHolders(PermissionNotification request) {
        if (request == null) {
            return;
        }
        notificationDeliveryService.notifyPermissionHolders(new NotifyPermissionHoldersRequest(
                request.tenantId(), request.permission(), request.title(), request.body(),
                request.kind(), request.link(), request.excludeUserId()));
    }
}
