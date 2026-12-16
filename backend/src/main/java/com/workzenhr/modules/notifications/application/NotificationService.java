package com.workzenhr.modules.notifications.application;

/**
 * Self-scoped inbox + preferences contract (TS api routes under
 * {@code modules/notifications/api/notifications/}).
 * <p>
 * {@code tenantId}/{@code userId} are explicit here because TS derives them
 * from the tenant session ({@code requireTenantContext}); the future impl
 * must scope every query by both and treat another user's notification id
 * as not-found, exactly like the TS routes. No implementation in this wave.
 */
public interface NotificationService {

    /**
     * GET list. {@code limit} 1-50 (default pageSize 15), {@code page}
     * 1-based, {@code pageSize} 1-100, {@code unreadOnly} filters readAt null.
     * Paginated when {@code page != null || unreadOnly != null} (TS rule).
     */
    NotificationListResult listNotifications(String tenantId, String userId,
                                             Integer limit, Integer page, Integer pageSize,
                                             Boolean unreadOnly);

    /** POST [id]/read — idempotent; unknown/other-user id must fail as not found. */
    MarkReadResult markAsRead(String tenantId, String userId, String notificationId);

    /** POST read-all — marks every unread row of the caller; returns updated count. */
    MarkAllReadResult markAllAsRead(String tenantId, String userId);

    /** GET preferences — stored prefs merged over all-enabled defaults, plus kind list. */
    NotificationPreferenceResult getPreferences(String tenantId, String userId);

    /** PUT preferences — merges request prefs over stored prefs (unknown kinds rejected by impl). */
    NotificationPreferenceResult updatePreferences(String tenantId, String userId,
                                                   UpdateNotificationPreferencesRequest request);
}
