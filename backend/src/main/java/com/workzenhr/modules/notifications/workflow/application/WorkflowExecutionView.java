package com.workzenhr.modules.notifications.workflow.application;

import java.time.Instant;

/**
 * Admin audit view of one workflow execution. {@code payloadJson} is included
 * deliberately: this read is tenant-scoped and gated on
 * {@code settings:manage}, and the audit trail is the debugging surface for
 * "why did/didn't this rule fire". {@code detailJson} carries per-action
 * result names only (no recipients).
 *
 * <p>{@code ruleVersionNo} (V26, additive) is the snapshot of the rule's
 * revision at evaluation time; {@code null} for executions written before
 * V26.
 */
public record WorkflowExecutionView(
        String id,
        String ruleId,
        Integer ruleVersionNo,
        String eventType,
        String status,
        String payloadJson,
        String detailJson,
        Instant createdAt
) {
}
