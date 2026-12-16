package com.workzenhr.modules.attendance.application;

import java.util.List;

/**
 * Mirrors TS {@code AttendanceRecordActorContext} (attendance-record.service).
 * Populated from the authenticated tenant session ({@code CurrentUserProvider})
 * by the controller — never from client headers.
 */
public record AttendanceRecordActorContext(
        String tenantId, String employeeId, List<String> permissions) {
}
