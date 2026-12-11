package com.workzenhr.modules.notifications.workflow.application;

import java.time.Instant;

/**
 * Admin read view of a workflow rule (tenant-scoped; no deleted rows surface).
 * {@code versionNo} (V26, additive) is the rule revision: 1 at create, +1 per
 * substantive patch (event/conditions/actions/effective-enabled changes).
 */
public record WorkflowRuleView(
        String id,
        String name,
        String eventType,
        String conditionsJson,
        String actionsJson,
        boolean enabled,
        int versionNo,
        String createdBy,
        Instant createdAt,
        Instant updatedAt
) {
}
