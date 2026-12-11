package com.workzenhr.modules.notifications.infrastructure;

import com.workzenhr.modules.notifications.application.NotificationDeliveryService;
import com.workzenhr.modules.notifications.application.NotifyEmployeeUserRequest;
import com.workzenhr.platform.tenant.EmployeeNotification;
import com.workzenhr.platform.tenant.EmployeeNotificationPort;
import org.springframework.stereotype.Component;

/**
 * Notifications-owned adapter for {@link EmployeeNotificationPort}: forwards to
 * the module's single delivery path ({@link NotificationDeliveryService}), so
 * preference muting, tenant/linked-login resolution, persist-then-push SSE and
 * best-effort semantics stay in one place.
 */
@Component
public class EmployeeNotificationPortAdapter implements EmployeeNotificationPort {

    private final NotificationDeliveryService notificationDeliveryService;

    public EmployeeNotificationPortAdapter(NotificationDeliveryService notificationDeliveryService) {
        this.notificationDeliveryService = notificationDeliveryService;
    }

    @Override
    public void notifyEmployee(EmployeeNotification request) {
        if (request == null) {
            return;
        }
        notificationDeliveryService.notifyEmployeeUser(new NotifyEmployeeUserRequest(
                request.tenantId(), request.employeeId(), request.title(), request.body(),
                request.kind(), request.link(), null));
    }
}
