package com.workzenhr.modules.attendance.application;

import java.util.List;

/** Session actor for Work From Home endpoints (mirrors CorrectionActorContext fields). */
public record WfhActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String actorUserId,
        String employeeId,
        List<String> permissions) {
}
