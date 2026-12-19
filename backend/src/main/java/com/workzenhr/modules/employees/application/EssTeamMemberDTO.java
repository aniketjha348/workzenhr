package com.workzenhr.modules.employees.application;

/**
 * One direct report in the MSS team pulse. {@code attendanceStatus} is null
 * unless the caller holds {@code attendance:read_all}; {@code onLeaveTypeName}
 * is the approved leave covering today (null when working); the pending count
 * is the reportee's pending leave requests.
 */
public record EssTeamMemberDTO(
        String employeeId,
        String name,
        String employeeCode,
        String designation,
        String department,
        String employmentStatus,
        String attendanceStatus,
        String onLeaveTypeName,
        int pendingLeaveCount) {
}
