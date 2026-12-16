package com.workzenhr.platform.tenant;

/**
 * Attendance-marking hook for an approved leave request, so the leave module can
 * put the employee's working days into {@code ON_LEAVE} without importing the
 * attendance module (ArchUnit: business-to-business imports forbidden; the
 * {@code attendance_record} table is attendance-owned). Adapter lives in
 * attendance infrastructure and is an optional collaborator — callers may hold
 * no adapter.
 *
 * <p>The port is deliberately dependency-free (plain ids + ISO date strings, no
 * module types) so {@code platform.tenant} stays foundation-only. The adapter
 * owns the per-day rule (which calendar days count as working days and which
 * existing rows a leave approval may or may not touch) and runs under the
 * caller's transaction, so the attendance rows commit or roll back with the
 * approved decision.
 */
public interface LeaveAttendanceMarkingPort {

    /**
     * Marks the approved leave on attendance for the notice's date range.
     * Implementations must be idempotent: approving the same range twice must
     * not create duplicate rows, and existing attendance facts (a punch, a
     * correction) are never overwritten.
     *
     * @param notice stable primitive payload (tenant, employee, date range)
     */
    void markApprovedLeave(LeaveAttendanceNotice notice);

    /**
     * Primitive payload for marking approved leave on attendance.
     *
     * @param tenantId    server-derived tenant of the leave request
     * @param employeeId  requester's employee id
     * @param startDate   first requested day, inclusive ({@code yyyy-MM-dd})
     * @param endDate     last requested day, inclusive ({@code yyyy-MM-dd})
     * @param leaveTypeId leave type of the approved request, may be {@code null}
     */
    record LeaveAttendanceNotice(
            String tenantId,
            String employeeId,
            String startDate,
            String endDate,
            String leaveTypeId) {
    }
}
