package com.workzenhr.modules.approvals.application;

import java.util.List;

/** Payload of {@code GET /approvals/delegations}: my handovers, both directions. */
public record ApprovalDelegationListResponse(
        List<ApprovalDelegationRow> outgoing,
        List<ApprovalDelegationRow> incoming) {

    public ApprovalDelegationListResponse {
        outgoing = outgoing == null ? List.of() : List.copyOf(outgoing);
        incoming = incoming == null ? List.of() : List.copyOf(incoming);
    }
}
