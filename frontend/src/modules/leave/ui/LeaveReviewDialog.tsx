"use client";

// Leave — approve/reject dialog for a single request (optional note).
// Thin adapter over kit ReviewNoteDialog (Dialog Batch 1 follow-up dedupe):
// this file's exported API is unchanged, so leave-approvals.tsx needs no
// changes. The adapter renders null while no request is under review; the
// kit mounts its note form only while open, so every reopen starts with a
// fresh note (no seeding state).
import type { LeaveRequestDTO } from "@/modules/leave/types";
import { fmtDate } from "@/shared/utils/format";
import { ReviewNoteDialog } from "@/components/shared/ReviewNoteDialog";
import { ApprovalProgress } from "@/modules/approvals/ui/ApprovalProgress";
import { leaveDaysLabel } from "./leave-format";

export function ReviewDialog({
  review,
  loading,
  onClose,
  onConfirm,
}: {
  review: { action: "approve" | "reject"; request: LeaveRequestDTO } | null;
  loading: boolean;
  onClose: () => void;
  onConfirm: (note?: string) => void;
}) {
  if (!review) return null;

  const r = review.request;
  return (
    <ReviewNoteDialog
      open
      onOpenChange={(next) => !next && onClose()}
      title={review.action === "approve" ? "Approve leave" : "Reject leave"}
      description={
        <>
          {r.employeeName} · {r.leaveTypeName} · {fmtDate(r.startDate)}
          {r.startDate !== r.endDate && <> – {fmtDate(r.endDate)}</>} ({leaveDaysLabel(r.days)})
        </>
      }
      extra={<ApprovalProgress entityId={r.id} />}
      optionalSuffix={review.action === "approve" ? " (optional)" : ""}
      placeholderApprove="Optional note for the employee"
      placeholderReject="e.g. Team crunch week — please re-plan"
      action={review.action}
      confirmLabel={review.action === "approve" ? "Approve" : "Reject"}
      loading={loading}
      noteRequired={review.action === "reject"}
      onConfirm={onConfirm}
    />
  );
}
