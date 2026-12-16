package com.workzenhr.modules.performance.application;

import java.util.List;

/** Port of {@code GoalActorContext} (services/goal.service.server.ts). */
public record GoalActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String employeeId,
        List<String> permissions
) {
}
