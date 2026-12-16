package com.workzenhr.modules.notifications.infrastructure;

import com.workzenhr.modules.auth.domain.TenantUser;
import com.workzenhr.modules.auth.infrastructure.TenantUserRepository;
import com.workzenhr.modules.notifications.domain.Notification;
import com.workzenhr.modules.notifications.domain.NotificationKind;
import com.workzenhr.platform.tenant.LeaveDecisionNotificationPort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adapter for {@link LeaveDecisionNotificationPort}: turns a leave decision into
 * an in-app {@code notifications} row (kind {@link NotificationKind#LEAVE}).
 *
 * <p>Recipient is the requester's {@code TenantUser}, resolved through the auth
 * foundation repository ({@code employeeId} is unique in auth) and verified
 * against the notification's tenant. A user who disabled the {@code LEAVE}
 * kind in {@code notification_preferences} is a silent no-op, matching the
 * existing delivery path. No email/SSE/queue work here — DB row only.
 *
 * <p>Runs under the caller's transaction: the leave module invokes the port
 * after persisting the decision, so the row commits or rolls back with it.
 */
@Component
@Transactional
public class LeaveDecisionNotificationAdapter implements LeaveDecisionNotificationPort {

    private static final String KIND = NotificationKind.LEAVE.name();
    private static final String LINK = "#/app/leave";

    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final TenantUserRepository tenantUserRepository;

    public LeaveDecisionNotificationAdapter(NotificationRepository notificationRepository,
                                            NotificationPreferenceRepository preferenceRepository,
                                            TenantUserRepository tenantUserRepository) {
        this.notificationRepository = notificationRepository;
        this.preferenceRepository = preferenceRepository;
        this.tenantUserRepository = tenantUserRepository;
    }

    @Override
    public void notifyLeaveDecision(LeaveDecisionNotice notice) {
        if (notice == null || isBlank(notice.tenantId()) || isBlank(notice.employeeId())) {
            return;
        }
        TenantUser user = tenantUserRepository
                .findByEmployeeIdAndDeletedAtIsNull(notice.employeeId())
                .orElse(null);
        if (user == null || user.getId() == null || !notice.tenantId().equals(user.getTenantId())) {
            return;
        }
        boolean muted = preferenceRepository
                .findByTenantIdAndUserId(notice.tenantId(), user.getId())
                .map(row -> isMuted(row.getPrefs(), KIND))
                .orElse(false);
        if (muted) {
            return;
        }
        notificationRepository.save(new Notification(
                notice.tenantId(), user.getId(),
                title(notice), body(notice), KIND, LINK));
    }

    private static String title(LeaveDecisionNotice notice) {
        if ("APPROVED".equals(notice.status())) {
            return "Leave request approved";
        }
        if ("REJECTED".equals(notice.status())) {
            return "Leave request rejected";
        }
        return "Leave request updated";
    }

    private static String body(LeaveDecisionNotice notice) {
        StringBuilder sb = new StringBuilder("Your leave request");
        if (notice.startDate() != null && notice.endDate() != null) {
            sb.append(" (").append(notice.startDate()).append(" to ").append(notice.endDate());
            if (notice.days() != null) {
                sb.append(", ").append(notice.days()).append(notice.days() == 1 ? " day" : " days");
            }
            sb.append(')');
        }
        if ("APPROVED".equals(notice.status())) {
            sb.append(" was approved.");
        } else if ("REJECTED".equals(notice.status())) {
            sb.append(" was rejected.");
        } else {
            sb.append(" was updated.");
        }
        if (notice.note() != null && !notice.note().isBlank()) {
            sb.append(" Note: ").append(notice.note().trim());
        }
        return sb.toString();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /**
     * Same rule as the delivery path's {@code NotificationPreferenceJson#isMuted}:
     * a whitespace-insensitive {@code "KIND":false} in the stored prefs text.
     */
    private static boolean isMuted(String prefsJson, String kind) {
        if (prefsJson == null || prefsJson.isBlank() || kind == null || kind.isBlank()) {
            return false;
        }
        return prefsJson.replaceAll("\\s+", "").contains("\"" + kind + "\":false");
    }
}
