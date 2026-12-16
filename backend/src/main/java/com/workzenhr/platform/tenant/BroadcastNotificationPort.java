package com.workzenhr.platform.tenant;

/**
 * Foundation port for tenant-wide in-app notifications (announcements).
 * The notifications module owns recipient resolution (ACTIVE logins only),
 * preference muting, persistence and realtime push; callers only describe
 * the message.
 */
public interface BroadcastNotificationPort {

    /**
     * Delivers the row to every ACTIVE login of the tenant except
     * {@code excludeUserId} and returns how many recipients received it.
     * Best-effort: never throws into the caller's business transaction.
     */
    int notifyActiveUsers(BroadcastNotification request);
}
