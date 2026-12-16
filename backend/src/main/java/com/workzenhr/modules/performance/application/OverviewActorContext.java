package com.workzenhr.modules.performance.application;

import java.util.List;

/** Port of {@code OverviewActorContext} (services/overview.service.server.ts). */
public record OverviewActorContext(
        String tenantId,
        String employeeId,
        List<String> permissions
) {
}
