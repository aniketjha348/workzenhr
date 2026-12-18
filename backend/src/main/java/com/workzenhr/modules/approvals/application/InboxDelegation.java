package com.workzenhr.modules.approvals.application;

import java.time.LocalDateTime;

/**
 * Active delegation shown as a banner in the unified Inbox: the incoming one
 * tells the delegate whose queue they are covering, the outgoing one reminds
 * the delegator where their decisions are going. {@code module} null = all.
 */
public record InboxDelegation(
        String id,
        String fromEmail,
        String toEmail,
        String module,
        String moduleLabel,
        String note,
        LocalDateTime startsAt,
        LocalDateTime endsAt) {
}
