package com.workzenhr.modules.approvals.application;

import java.util.List;

/**
 * Payload of {@code GET /inbox}: my actionable approval rows plus the active
 * delegations that explain why someone else's queue may be visible to me
 * (incoming) or mine to someone else (outgoing). Both lists are empty when no
 * handover is active.
 */
public record InboxResponse(
        List<InboxRow> rows,
        List<InboxDelegation> incomingDelegations,
        List<InboxDelegation> outgoingDelegations) {

    public InboxResponse {
        rows = rows == null ? List.of() : List.copyOf(rows);
        incomingDelegations = incomingDelegations == null ? List.of() : List.copyOf(incomingDelegations);
        outgoingDelegations = outgoingDelegations == null ? List.of() : List.copyOf(outgoingDelegations);
    }

    /** Pre-delegation shape (tests / callers that only care about the rows). */
    public InboxResponse(List<InboxRow> rows) {
        this(rows, List.of(), List.of());
    }
}
