package com.workzenhr.modules.notifications.infrastructure;

import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.platform.tenant.BroadcastNotification;
import com.workzenhr.platform.tenant.BroadcastNotificationPort;
import org.springframework.stereotype.Component;

/**
 * Notifications-owned adapter for {@link BroadcastNotificationPort}: resolves
 * the tenant's ACTIVE logins and delivers one row per user through
 * {@link DirectUserNotificationSender}, which keeps the module's delivery
 * contract (preference mute gate, persist first, push after commit).
 *
 * <p>User-id addressing is deliberate: the employee path needs an employee
 * link, and owner/HR logins may not have one.
 */
@Component
public class BroadcastNotificationPortAdapter implements BroadcastNotificationPort {

    private static final String ACTIVE = "ACTIVE";

    private final TenantUserRepository tenantUserRepository;
    private final DirectUserNotificationSender directUserNotificationSender;

    public BroadcastNotificationPortAdapter(TenantUserRepository tenantUserRepository,
                                            DirectUserNotificationSender directUserNotificationSender) {
        this.tenantUserRepository = tenantUserRepository;
        this.directUserNotificationSender = directUserNotificationSender;
    }

    @Override
    public int notifyActiveUsers(BroadcastNotification request) {
        if (request == null || request.tenantId() == null || request.tenantId().isBlank()) {
            return 0;
        }
        var users = tenantUserRepository
                .findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc(request.tenantId());
        int delivered = 0;
        for (TenantUser user : users) {
            if (user == null || user.getId() == null) {
                continue;
            }
            if (!ACTIVE.equals(user.getStatus()) || user.getId().equals(request.excludeUserId())) {
                continue;
            }
            if (directUserNotificationSender.deliverToUser(request.tenantId(), user.getId(),
                    request.title(), request.body(), request.kind(), request.link())) {
                delivered++;
            }
        }
        return delivered;
    }
}
