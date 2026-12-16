package com.workzenhr.modules.performance.application;

import java.util.List;

/** Port of {@code ReviewActorContext} (services/review-dto.server.ts). */
public record ReviewActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String actorUserId,
        String employeeId,
        List<String> permissions
) {
}
