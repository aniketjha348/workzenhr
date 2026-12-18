package com.workzenhr.modules.approvals.application;

import java.time.LocalDateTime;

/**
 * One delegation as the UI reads it. {@code direction} is resolved by the
 * endpoint (OUTGOING = I delegated, INCOMING = someone delegated to me);
 * {@code active} is computed at read time from the window and revocation.
 */
public record ApprovalDelegationRow(
        String id,
        String delegatorUserId,
        String delegatorEmail,
        String delegateUserId,
        String delegateEmail,
        String module,
        String moduleLabel,
        String note,
        LocalDateTime startsAt,
        LocalDateTime endsAt,
        boolean active,
        LocalDateTime revokedAt) {
}
