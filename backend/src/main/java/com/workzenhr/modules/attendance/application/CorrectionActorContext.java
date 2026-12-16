package com.workzenhr.modules.attendance.application;

import java.util.List;

/** Mirrors TS {@code CorrectionActorContext} (correction-dto.server). */
public record CorrectionActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String actorUserId,
        String employeeId,
        List<String> permissions) {
}
