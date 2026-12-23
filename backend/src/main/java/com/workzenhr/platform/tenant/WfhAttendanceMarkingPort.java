package com.workzenhr.platform.tenant;

import java.util.List;

/**
 * Attendance-marking hook for an approved work-from-home request, so the
 * attendance module owns the {@code attendance_record} write while the WFH
 * workflow never imports it (ArchUnit: business-to-business imports
 * forbidden). Adapter lives in attendance infrastructure and is an optional
 * collaborator - callers may hold no adapter.
 *
 * <p>The payload is deliberately primitive (ids + ISO dates) so
 * {@code platform.tenant} stays foundation-only. The caller computes the
 * working dates (holidays and weekly offs already excluded); the adapter owns
 * the per-day write rule and is idempotent: existing attendance facts are
 * never overwritten.
 */
public interface WfhAttendanceMarkingPort {

    /**
     * Marks approved work-from-home days on attendance. Implementations must
     * be idempotent and create-only: a day that already has any attendance row
     * (a punch, leave, a correction) is left untouched.
     *
     * @param notice stable primitive payload (tenant, employee, working dates)
     */
    void markApprovedWfh(WfhAttendanceNotice notice);

    /**
     * @param tenantId   server-derived tenant of the WFH request
     * @param employeeId requester's employee id
     * @param dates      working dates to mark, ISO {@code yyyy-MM-dd}
     * @param halfDay    whether the request is a half day (marker note only)
     * @param requestId  WFH request id for traceability
     */
    record WfhAttendanceNotice(
            String tenantId,
            String employeeId,
            List<String> dates,
            boolean halfDay,
            String requestId) {
    }
}
