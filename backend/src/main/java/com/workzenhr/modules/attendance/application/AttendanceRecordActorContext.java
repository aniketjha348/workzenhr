package com.workzenhr.modules.attendance.application;

import java.util.List;

/**
 * Mirrors TS {@code AttendanceRecordActorContext} (attendance-record.service).
 * TODO: populate from the authenticated tenant context (auth module) instead
 * of headers once that contract lands.
 */
public record AttendanceRecordActorContext(
        String tenantId, String employeeId, List<String> permissions) {
}
