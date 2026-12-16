package com.workzenhr.modules.notifications.infrastructure;

import com.workzenhr.modules.notifications.application.NotificationStreamService;
import com.workzenhr.modules.notifications.domain.Notification;
import com.workzenhr.modules.notifications.application.NotificationDTO;
import com.workzenhr.modules.notifications.infrastructure.NotificationPreferenceRepository;
import com.workzenhr.modules.notifications.infrastructure.NotificationRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * User-id-addressed delivery for messages that are not tied to an employee
 * record (announcements to HR-only logins). Keeps the same contract as the
 * employee path: preference mute gate, persist first, push after commit.
 */
@Component
public class DirectUserNotificationSender {

    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final NotificationStreamService streamService;

    public DirectUserNotificationSender(NotificationRepository notificationRepository,
                                        NotificationPreferenceRepository preferenceRepository,
                                        NotificationStreamService streamService) {
        this.notificationRepository = notificationRepository;
        this.preferenceRepository = preferenceRepository;
        this.streamService = streamService;
    }

    /** Persists (respecting preferences) and pushes after commit; true when a row was stored. */
    @Transactional
    public boolean deliverToUser(String tenantId, String userId, String title, String body,
                                 String kind, String link) {
        if (title == null || title.isBlank() || userId == null) {
            return false;
        }
        String resolvedKind = kind == null || kind.isBlank() ? "SYSTEM" : kind;
        String resolvedLink = link == null || link.isBlank() ? "#/app/ess" : link;
        boolean muted = preferenceRepository.findByTenantIdAndUserId(tenantId, userId)
                .map(row -> com.workzenhr.modules.notifications.application.NotificationPreferenceJson
                        .isMuted(row.getPrefs(), resolvedKind))
                .orElse(false);
        if (muted) {
            return false;
        }
        Notification saved = notificationRepository.save(
                new Notification(tenantId, userId, title, body, resolvedKind, resolvedLink));
        if (saved == null) {
            return false;
        }
        NotificationDTO dto = new NotificationDTO(saved.getId(), saved.getTitle(), saved.getBody(),
                saved.getKind(), saved.getLink(), saved.getReadAt(), saved.getCreatedAt());
        Runnable push = () -> {
            try {
                streamService.publish(tenantId, userId, dto);
            } catch (RuntimeException ignored) {
                // realtime is best-effort
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    push.run();
                }
            });
        } else {
            push.run();
        }
        return true;
    }
}
