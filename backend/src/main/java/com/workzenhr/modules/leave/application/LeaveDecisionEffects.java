package com.workzenhr.modules.leave.application;

import com.workzenhr.modules.leave.domain.LeaveRequest;
import com.workzenhr.platform.tenant.LeaveAttendanceMarkingPort;
import com.workzenhr.platform.tenant.LeaveAttendanceMarkingPort.LeaveAttendanceNotice;
import com.workzenhr.platform.tenant.LeaveDecisionNotificationPort;
import com.workzenhr.platform.tenant.LeaveDecisionNotificationPort.LeaveDecisionNotice;
import org.springframework.beans.factory.ObjectProvider;

import java.math.BigDecimal;

/**
 * Best-effort decision side effects (notification + ON_LEAVE attendance
 * marking), extracted from {@link LeaveRequestServiceImpl} without
 * behaviour change. The facade invokes these in the original order —
 * notification first, then (approve only) attendance marking — after the
 * decision is persisted and still inside its transaction. Either provider
 * may be null (legacy/unit-test construction) or have no bean; those cases
 * skip silently. Attendance marking swallows adapter failures exactly as
 * before (a broken adapter must not un-approve); the notification call is
 * deliberately NOT wrapped, preserving the original failure semantics.
 * Fractional (half-day) totals pass a null day count to the notification
 * port, as before.
 */
final class LeaveDecisionEffects {

    private final ObjectProvider<LeaveDecisionNotificationPort> decisionNotifier;
    private final ObjectProvider<LeaveAttendanceMarkingPort> attendanceMarking;

    LeaveDecisionEffects(ObjectProvider<LeaveDecisionNotificationPort> decisionNotifier,
                         ObjectProvider<LeaveAttendanceMarkingPort> attendanceMarking) {
        this.decisionNotifier = decisionNotifier;
        this.attendanceMarking = attendanceMarking;
    }

    /** Best-effort hook through the foundation port (see class docs). */
    void publishDecisionNotification(String tenantId, LeaveRequest request) {
        if (decisionNotifier == null) {
            return;
        }
        LeaveDecisionNotificationPort port = decisionNotifier.getIfAvailable();
        if (port == null) {
            return;
        }
        String note = request.getReviewNote();
        port.notifyLeaveDecision(new LeaveDecisionNotice(
                tenantId,
                request.getEmployeeId(),
                request.getId(),
                request.getStatus(),
                request.getStartDate(),
                request.getEndDate(),
                notificationDays(request.getDays()),
                note == null || note.isBlank() ? null : note.trim()));
    }

    /** Best-effort ON_LEAVE marking hook (see class docs); the adapter itself is create-only/idempotent. */
    void markApprovedLeaveOnAttendance(String tenantId, LeaveRequest request) {
        if (attendanceMarking == null) {
            return;
        }
        LeaveAttendanceMarkingPort port = attendanceMarking.getIfAvailable();
        if (port == null) {
            return;
        }
        try {
            port.markApprovedLeave(new LeaveAttendanceNotice(
                    tenantId,
                    request.getEmployeeId(),
                    request.getStartDate(),
                    request.getEndDate(),
                    BalanceEffects.requestTypeId(request)));
        } catch (RuntimeException ex) {
            // Attendance marking is a side effect of an already-persisted
            // decision; a broken adapter must not un-approve the request.
        }
    }

    /**
     * The foundation notification port carries whole-day counts (Integer).
     * Fractional (half-day) totals pass null -- the adapter then omits the
     * day count instead of stating a wrong whole number. Port widening to
     * BigDecimal is a platform follow-up.
     */
    private static Integer notificationDays(BigDecimal days) {
        if (days == null) {
            return null;
        }
        try {
            return days.intValueExact();
        } catch (ArithmeticException ex) {
            return null;
        }
    }
}
