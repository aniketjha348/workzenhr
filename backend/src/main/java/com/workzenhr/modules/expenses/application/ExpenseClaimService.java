package com.workzenhr.modules.expenses.application;

/**
 * Expense-claim operations ported from the TS services
 * ({@code expense-claim-list.service.server.ts},
 * {@code expense-claim-create.service.server.ts},
 * {@code expense-claim-action.service.server.ts}, re-exported by
 * {@code expense-claim.service.server.ts}). No implementation yet.
 *
 * <p>Behavior the implementation must preserve (business rules that live in
 * the TS services, with HTTP permission/maintenance gates in the routes):
 * <ul>
 *   <li>List: {@code scope=all} requires {@code expenses:read_all} or
 *       {@code expenses:approve}; approve-only callers never see others'
 *       DRAFTs (an explicit DRAFT filter yields an empty result). Personal
 *       stats always reflect the caller; workspace stats are only populated
 *       for read-all/approve callers. Rows are soft-delete-filtered and
 *       ordered by {@code createdAt} descending.</li>
 *   <li>Get by id: owner, any {@code expenses:read_all} holder, or an approver
 *       for submitted-onwards claims only.</li>
 *   <li>Create: requires the caller's employee profile; {@code expenseDate}
 *       must fall in {@code [today-90d, today]} (422 otherwise);
 *       {@code submit=false} creates a DRAFT, otherwise SUBMITTED (which
 *       notifies expense approvers); category defaults to {@code OTHER};
 *       writes a tenant audit {@code expenses.created}.</li>
 *   <li>Action (PATCH): state machine
 *       {@code DRAFT -> SUBMITTED -> APPROVED/REJECTED -> REIMBURSED}.
 *       Submit is owner-only and re-validates the 90-day window; approve /
 *       reject require SUBMITTED, reimburse requires APPROVED, and the
 *       self-approval block forbids deciding your own claim. Transitions are
 *       status-guarded writes (see the repository). Submissions notify
 *       approvers, decisions notify the claim owner, and every action writes
 *       a tenant audit {@code expenses.<past-tense>}.</li>
 *   <li>Delete: owner may soft-delete their own DRAFT claims only (guarded
 *       write); writes a tenant audit {@code expenses.deleted}.</li>
 * </ul>
 *
 * <p>Cross-module work the implementation will need (notifications, tenant
 * audit, employee/user lookups, permission-holder fan-out) is listed in
 * {@code docs/modules/expenses.md}; it is not part of this interface.
 */
public interface ExpenseClaimService {

    ExpenseClaimListResponse listExpenseClaims(ExpenseActorContext ctx, ExpenseListQuery query);

    ExpenseClaimDTO getExpenseClaim(ExpenseActorContext ctx, String id);

    ExpenseClaimDTO createExpenseClaim(ExpenseActorContext ctx, CreateExpenseClaimRequest body);

    ExpenseClaimDTO applyExpenseClaimAction(
            ExpenseActorContext ctx, String id, ExpenseClaimActionRequest body);

    void deleteExpenseClaim(ExpenseActorContext ctx, String id);
}
