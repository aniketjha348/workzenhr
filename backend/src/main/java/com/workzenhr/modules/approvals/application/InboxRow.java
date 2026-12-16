package com.workzenhr.modules.approvals.application;

import com.workzenhr.modules.approvals.domain.ApprovalModule;
import java.time.LocalDateTime;

/** Row shape returned by {@code GET /inbox} ({@code InboxRow} in types.ts). */
public record InboxRow(
        String id,
        ApprovalModule module,
        String entityType,
        String entityId,
        Integer level,
        LocalDateTime createdAt,
        String title,
        String detail,
        String link) {
}
