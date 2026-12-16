package com.workzenhr.modules.notifications.application;

/**
 * Tier-1 producer contract — port of {@code notifyPermissionHolders} /
 * {@code notifyEmployeeUser} in {@code notification-delivery.server.ts}
 * (re-exported by {@code modules/notifications/index.ts}).
 * <p>
 * Future server-side producers (leave, approvals, expenses, attendance,
 * recruitment, performance, communications, daily-ops jobs) call this
 * instead of writing {@code Notification} rows directly. Semantics kept by
 * the impl: delivery is inline on the caller thread (the TS fallback — there
 * is no BullMQ queue), best-effort (never breaks the triggering API response),
 * preference-muted kinds are filtered, the acting user is excluded, and
 * persist-then-push (DB row first, then an after-commit SSE push). Email
 * mirroring is the one remaining deferred piece (no mail sender in-tree).
 */
public interface NotificationDeliveryService {

    /** Notify every active holder of {@code permission} in the tenant, excluding {@code excludeUserId}. */
    void notifyPermissionHolders(NotifyPermissionHoldersRequest request);

    /** Notify the TenantUser linked to {@code employeeId}; silent no-op when no login exists. */
    void notifyEmployeeUser(NotifyEmployeeUserRequest request);
}
