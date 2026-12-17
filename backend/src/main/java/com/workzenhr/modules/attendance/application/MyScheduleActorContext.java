package com.workzenhr.modules.attendance.application;

/**
 * Actor for the employee self-service schedule: tenant and linked employee
 * come from the session (never from the request).
 */
public record MyScheduleActorContext(String tenantId, String employeeId) {
}
