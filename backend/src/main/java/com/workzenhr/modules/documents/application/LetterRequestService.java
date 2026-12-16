package com.workzenhr.modules.documents.application;

/**
 * Letter-request operations — port of {@code letter-request.service.server.ts}
 * plus the decision/issue flow in {@code letter-issue.service.server.ts}.
 * Interface only. Approve/reject/issue require perm letters:manage
 * (enforced in the controller and in the service implementation); issue
 * renders the template into an immutable snapshot (placeholders resolved
 * from employee + tenant data, unknown placeholders left untouched),
 * assigns a per-year serial {@code LTR-YYYY-0001}, notifies the employee
 * (notifications module, cross-module TODO) and writes a tenant audit.
 * Templates flagged requiresApproval must be APPROVED before issue;
 * direct-issue templates may issue from PENDING.
 */
public interface LetterRequestService {

    /**
     * GET /letters/requests — scope "mine" (default); "all" needs
     * letters:manage, otherwise silently scoped to the caller. Optional
     * status filter. Defaults page 1, pageSize 20.
     */
    LetterRequestListResponse listLetterRequests(LetterActorContext ctx, LetterRequestListQuery query);

    /**
     * POST /letters/requests (perm letters:request + employee profile) —
     * creates a PENDING request against an existing active template.
     */
    LetterRequestDTO createLetterRequest(LetterActorContext ctx, String employeeId, LetterRequestCreateInput input);

    /** GET /letters/requests/{id} — the requester or any letters:manage user. */
    LetterRequestDTO getLetterRequest(LetterActorContext ctx, String id);

    /**
     * PATCH /letters/requests/{id} (perm letters:manage) — action
     * approve/reject (PENDING only, guarded transition) or issue
     * (PENDING for direct-issue templates, APPROVED otherwise).
     */
    LetterRequestDTO actOnLetterRequest(LetterActorContext ctx, String id, LetterRequestActionInput input);
}
