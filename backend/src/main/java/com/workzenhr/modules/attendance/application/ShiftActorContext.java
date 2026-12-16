package com.workzenhr.modules.attendance.application;

/** Mirrors TS {@code ShiftActorContext} (shift.service). */
public record ShiftActorContext(String tenantId, String actorEmail, String actorRole) {
}
