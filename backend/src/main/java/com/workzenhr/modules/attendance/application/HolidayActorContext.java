package com.workzenhr.modules.attendance.application;

/** Mirrors TS {@code HolidayActorContext} (holiday.service). */
public record HolidayActorContext(String tenantId, String actorEmail, String actorRole) {
}
