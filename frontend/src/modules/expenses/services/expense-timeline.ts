// Expenses module -- claim status timeline (issue #115).
//
// Pure derivation from the claim row: submitted -> approved -> finance ->
// paid, with the rejected branch. The approvals chain (levels within
// "approved") is rendered separately by ApprovalProgress, so this timeline
// stays cheap enough for every table row.
import type { ExpenseClaimDTO } from "@/modules/expenses/types";

export type TimelineState = "done" | "current" | "upcoming" | "rejected";

export interface ClaimTimelineStep {
  key: "submitted" | "approved" | "finance" | "paid";
  label: string;
  state: TimelineState;
  /** ISO timestamp when the step happened (null while pending). */
  at: string | null;
  /** Short context (reviewer, rejection note). */
  detail?: string;
}

export type ClaimTimelineSource = Pick<
  ExpenseClaimDTO,
  | "status"
  | "createdAt"
  | "submittedAt"
  | "decidedAt"
  | "reimbursedAt"
  | "approverEmail"
  | "reviewNote"
>;

/** Full ordered timeline for the claim card / detail dialog. */
export function claimTimeline(claim: ClaimTimelineSource): ClaimTimelineStep[] {
  const status = claim.status;
  const isDraft = status === "DRAFT";
  const isRejected = status === "REJECTED";
  const submitted = !isDraft;
  const decided = status === "APPROVED" || status === "REIMBURSED" || isRejected;
  const paid = status === "REIMBURSED";

  const steps: ClaimTimelineStep[] = [
    {
      key: "submitted",
      label: isDraft ? "Submit for approval" : "Submitted",
      state: isDraft ? "current" : "done",
      at: isDraft ? null : claim.submittedAt ?? claim.createdAt,
    },
  ];

  if (isRejected) {
    steps.push({
      key: "approved",
      label: "Rejected",
      state: "rejected",
      at: claim.decidedAt,
      detail: [claim.approverEmail, claim.reviewNote].filter(Boolean).join(" · ") || undefined,
    });
  } else if (decided) {
    steps.push({
      key: "approved",
      label: "Approved",
      state: "done",
      at: claim.decidedAt,
      detail: claim.approverEmail ?? undefined,
    });
  } else {
    steps.push({
      key: "approved",
      label: "Approval",
      state: submitted ? "current" : "upcoming",
      at: null,
    });
  }

  const financeState: TimelineState = isRejected
    ? "upcoming"
    : paid
      ? "done"
      : decided
        ? "current"
        : "upcoming";
  steps.push({
    key: "finance",
    label: "Finance review",
    state: financeState,
    at: paid ? claim.reimbursedAt ?? null : null,
  });

  steps.push({
    key: "paid",
    label: "Paid",
    state: paid ? "done" : "upcoming",
    at: paid ? claim.reimbursedAt : null,
  });

  return steps;
}

/** One-line stage summary for the claim row (the timeline stays in the detail). */
export function claimStage(claim: ClaimTimelineSource): { label: string; state: TimelineState } {
  switch (claim.status) {
    case "DRAFT":
      return { label: "Draft", state: "current" };
    case "SUBMITTED":
      return { label: "Awaiting approval", state: "current" };
    case "APPROVED":
      return { label: "Finance review", state: "current" };
    case "REJECTED":
      return { label: "Rejected", state: "rejected" };
    case "REIMBURSED":
      return { label: "Paid", state: "done" };
    default:
      return { label: claim.status, state: "upcoming" };
  }
}
