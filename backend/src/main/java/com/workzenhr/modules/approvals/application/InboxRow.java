package com.workzenhr.modules.approvals.application;

import com.workzenhr.modules.approvals.domain.ApprovalModule;
import java.time.LocalDateTime;

/**
 * Row shape returned by {@code GET /inbox} ({@code InboxRow} in types.ts).
 *
 * <p>{@code delegatedFromEmail} is set when the row reached this inbox through
 * an active out-of-office delegation rather than a direct assignment; the
 * step's own approver is still the delegator, so the UI can say who is being
 * covered. It is null for ordinary rows.
 */
public record InboxRow(
        String id,
        ApprovalModule module,
        String entityType,
        String entityId,
        Integer level,
        LocalDateTime createdAt,
        String title,
        String detail,
        String link,
        String delegatedFromEmail) {

    /** Pre-delegation shape (tests and callers that never delegate). */
    public InboxRow(String id, ApprovalModule module, String entityType, String entityId,
                    Integer level, LocalDateTime createdAt, String title, String detail,
                    String link) {
        this(id, module, entityType, entityId, level, createdAt, title, detail, link, null);
    }
}
