package com.workzenhr.modules.leave.application;

/**
 * Port of TS services/leave-request.service.server.ts (entry re-exporting
 * leave-request-query/create) + leave-decision.service.server.ts
 * (interface only, no impl).
 *
 * Impl notes carried from TS (see leave.md for detail):
 * - list: scope mine|team|all; team/all need leave:read_all; team =
 *   reports (managerId = caller) + caller; no employee profile -&gt; team
 *   degenerates to all. Defaults page 1, pageSize 15.
 * - create: transactional; range window [-365d, +730d] in tenant zone;
 *   working days exclude weekly-offs + holidays; overlap guard
 *   (PENDING/APPROVED, same employee); per-employee serialization +
 *   locked per-leave-year balance rows (lazy-create entitled =
 *   annualQuota), carry-forward allowance, paid-type balance check,
 *   pending increments, segments, ledger REQUESTED rows; post-response
 *   approval-chain materialisation + notifications (approvals /
 *   notifications modules, cross-module TODO).
 * - decide (approve/reject/cancel): PENDING only; cancel = requester
 *   only; no self-approval; active approval chain owns authorization
 *   (current step approver only), else leave:approve + direct manager
 *   or OWNER/HR_ADMIN/HR_MANAGER; approve moves pending-&gt;used per
 *   segment and marks attendance ON_LEAVE for elapsed working days;
 *   reject/cancel release pending; guarded status transitions; audits
 *   leave.request.created/approved/rejected/cancelled/step_approved.
 */
public interface LeaveRequestService {

    /**
     * GET /leave/requests.
     *
     * @param mineEmployeeId caller's employee id when scope resolves to
     *                       "mine" (route-resolved, as in TS; null for
     *                       team/all scopes)
     */
    LeaveRequestListResponse listLeaveRequests(
            LeaveActorContext ctx, String mineEmployeeId, LeaveRequestListQuery query);

    /** POST /leave/requests (perm leave:request; employeeId route-resolved). */
    CreateLeaveRequestResponse createLeaveRequest(
            LeaveActorContext ctx, String employeeId, CreateLeaveRequestRequest body);

    /**
     * POST /leave/requests/preview - read-only mirror of the create gates
     * (day count, balance/exceed behaviour, eligibility, blackout, overlap,
     * document rule, team staffing) so the dialog can explain a rejection
     * before it happens. Writes nothing; create remains authoritative.
     *
     * @param callerEmployeeId the caller's own employee id (null when the
     *                         session has no employee profile); a preview
     *                         for another employee requires
     *                         {@code leave:read_all} or {@code leave:approve}
     */
    LeavePreviewResponse previewLeaveRequest(
            LeaveActorContext ctx, String callerEmployeeId, LeavePreviewRequest body);

    /** PATCH /leave/requests/[id] - approve / reject / cancel. */
    LeaveRequestDecisionResponse decideLeaveRequest(
            LeaveActorContext ctx, String id, LeaveRequestActionRequest body);
}
