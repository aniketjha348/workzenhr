package com.workzenhr.modules.attendance.application;

import java.util.List;

/** Session actor for swap endpoints (mirrors CorrectionActorContext fields). */
public record SwapActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String employeeId,
        List<String> permissions) {
}
