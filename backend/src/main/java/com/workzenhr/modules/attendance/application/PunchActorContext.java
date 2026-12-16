package com.workzenhr.modules.attendance.application;

/**
 * Mirrors TS {@code PunchActorContext} (punch.service). {@code timezone} is
 * the tenant IANA zone when the caller already holds it (nullable).
 */
public record PunchActorContext(String tenantId, String employeeId, String timezone) {
}
