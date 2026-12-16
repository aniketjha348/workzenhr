package com.workzenhr.platform.tenant;

/**
 * In-app notification hook for leave decisions (approve / reject), so the leave
 * module can raise a user-facing notification without importing the
 * notifications module (ArchUnit: business-to-business imports forbidden; the
 * notifications table is notifications-owned). Adapter lives in notifications
 * infrastructure and is an optional collaborator — callers may hold no adapter.
 *
 * <p>The port is deliberately dependency-free (plain ids + enum-like strings,
 * no module types) so {@code platform.tenant} stays foundation-only. The
 * adapter resolves the employee's login user, honours the user's
 * {@code NotificationPreference} for kind {@code LEAVE}, and inserts the inbox
 * row under the caller's transaction.
 */
public interface LeaveDecisionNotificationPort {

    /**
     * Raises one in-app notification for the decision on a leave request.
     *
     * @param notice stable primitive payload (tenant, employee, request, decision)
     */
    void notifyLeaveDecision(LeaveDecisionNotice notice);

    /**
     * Primitive payload for a leave decision notification.
     *
     * @param tenantId       server-derived tenant of the leave request
     * @param employeeId     requester's employee id (the recipient)
     * @param leaveRequestId leave request the decision applies to
     * @param status         decided status, {@code APPROVED} or {@code REJECTED}
     * @param startDate      requested start date ({@code yyyy-MM-dd}), may be {@code null}
     * @param endDate        requested end date ({@code yyyy-MM-dd}), may be {@code null}
     * @param days           number of leave days, may be {@code null}
     * @param note           reviewer note, may be {@code null}
     */
    record LeaveDecisionNotice(
            String tenantId,
            String employeeId,
            String leaveRequestId,
            String status,
            String startDate,
            String endDate,
            Integer days,
            String note) {
    }
}
