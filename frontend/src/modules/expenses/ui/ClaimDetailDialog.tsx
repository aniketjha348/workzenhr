"use client";

// Expense claim detail dialog. Split from ExpensesPage.tsx
// (behavior-preserving); issue #115 adds the status timeline, the approval
// chain stage, the inline receipt (with owner receipt upload) and the finance
// payroll hand-off.
import type { ReactNode } from "react";
import { useMutation } from "@tanstack/react-query";
import { toast } from "sonner";
import type { ExpenseClaimDTO } from "@/modules/expenses/types";
import { fmtDate, fmtDateTime, inr } from "@/shared/utils/format";
import { api } from "@/shared/middleware/client-api.client";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { ApprovalProgress } from "@/modules/approvals/ui/ApprovalProgress";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { EXPENSES_URL, categoryLabel } from "./expenses-constants";
import { ClaimTimeline } from "./ClaimTimeline";
import { ReceiptPreview } from "./ReceiptPreview";

export function ClaimDetailDialog({
  claim,
  open,
  onOpenChange,
  canAttachReceipt = false,
  onReceiptAttached,
}: {
  claim: ExpenseClaimDTO | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Owner of a claim that can still change (draft/submitted/rejected). */
  canAttachReceipt?: boolean;
  onReceiptAttached?: (claim: ExpenseClaimDTO) => void;
}) {
  const attach = useMutation({
    mutationFn: (file: File) => {
      const fd = new FormData();
      fd.append("file", file);
      return api.postForm<{ claim: ExpenseClaimDTO }>(`${EXPENSES_URL}/${claim?.id ?? ""}/receipt`, fd);
    },
    onSuccess: (result) => {
      toast.success(claim?.hasReceipt ? "Receipt replaced." : "Receipt attached.");
      const updated = result?.claim;
      if (updated) onReceiptAttached?.(updated);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>{claim?.title ?? "Expense claim"}</DialogTitle>
          <DialogDescription>
            {claim ? `${claim.employeeName} · ${categoryLabel(claim.category)} · ${fmtDate(claim.expenseDate)}` : ""}
          </DialogDescription>
        </DialogHeader>
        {claim && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center gap-3">
              <StatusBadge value={claim.status} />
              <span className="text-sm text-muted-foreground">Amount {inr(claim.amount, { decimals: 2 })}</span>
              {claim.includeInPayroll && (
                <span className="text-xs text-muted-foreground">
                  Payroll{claim.payrollMonth ? ` · ${claim.payrollMonth}` : ""}
                </span>
              )}
            </div>

            <ClaimTimeline claim={claim} />

            <div className="divide-y rounded-lg border text-sm">
              <DetailRow label="Employee" value={`${claim.employeeName} · ${claim.employeeCode}`} />
              <DetailRow label="Expense date" value={fmtDate(claim.expenseDate)} />
              <DetailRow label="Created" value={fmtDateTime(claim.createdAt)} />
              {claim.submittedAt && <DetailRow label="Submitted" value={fmtDateTime(claim.submittedAt)} />}
              {claim.description && <DetailRow label="Description" value={claim.description} />}
              {claim.receiptName && (
                <DetailRow
                  label="Receipt"
                  value={claim.hasReceipt ? claim.receiptName : `${claim.receiptName} (no file attached)`}
                />
              )}
              <DetailRow label="Reviewer" value={claim.approverEmail ?? "—"} />
              {claim.reviewNote && <DetailRow label="Review note" value={claim.reviewNote} />}
              {claim.decidedAt && <DetailRow label="Decided" value={fmtDateTime(claim.decidedAt)} />}
              {claim.reimbursedAt && <DetailRow label="Reimbursed" value={fmtDateTime(claim.reimbursedAt)} />}
            </div>

            {claim.hasReceipt && <ReceiptPreview claim={claim} />}

            {canAttachReceipt && (
              <div className="space-y-1.5">
                <label htmlFor="claim-attach-receipt" className="text-sm font-medium">
                  {claim.hasReceipt ? "Replace receipt" : "Attach receipt"}
                </label>
                <Input
                  id="claim-attach-receipt"
                  type="file"
                  accept=".pdf,.png,.jpg,.jpeg,.webp"
                  disabled={attach.isPending}
                  onChange={(e) => {
                    const file = e.target.files?.[0];
                    if (file) attach.mutate(file);
                    e.target.value = "";
                  }}
                />
                <p className="text-xs text-muted-foreground">PDF, PNG, JPEG or WebP up to 5 MB.</p>
              </div>
            )}

            <ApprovalProgress entityType="EXPENSE_CLAIM" entityId={claim.id} />
          </div>
        )}
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Close
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function DetailRow({ label, value }: { label: string; value: ReactNode }) {
  return (
    <div className="flex items-start justify-between gap-4 px-3 py-2">
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="text-right font-medium">{value}</dd>
    </div>
  );
}
