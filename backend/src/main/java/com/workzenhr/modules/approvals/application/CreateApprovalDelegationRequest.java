package com.workzenhr.modules.approvals.application;

import java.time.LocalDateTime;

/**
 * Payload of {@code POST /approvals/delegations}. {@code module} is optional
 * (null = every module); the window is validated by the service (end after
 * start, end in the future, at most 90 days).
 */
public record CreateApprovalDelegationRequest(
        String delegateUserId,
        String module,
        String note,
        LocalDateTime startsAt,
        LocalDateTime endsAt) {
}
