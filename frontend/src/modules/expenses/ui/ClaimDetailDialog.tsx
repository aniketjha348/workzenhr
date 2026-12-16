"use client";

// Expense claim detail dialog. Split from ExpensesPage.tsx
// (behavior-preserving).
import type { ReactNode } from "react";
import type { ExpenseClaimDTO } from "@/modules/expenses/types";
import { fmtDate, fmtDateTime, inr } from "@/shared/utils/format";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { categoryLabel } from "./expenses-constants";

export function ClaimDetailDialog({
  claim,
  open,
  onOpenChange,
}: {
  claim: ExpenseClaimDTO | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>{claim?.title ?? "Expense claim"}</DialogTitle>
          <DialogDescription>
            {claim ? `${claim.employeeName} · ${categoryLabel(claim.category)} · ${fmtDate(claim.expenseDate)}` : ""}
          </DialogDescription>
        </DialogHeader>
        {claim && (
          <div className="space-y-4">
            <div className="flex items-center gap-3">
              <StatusBadge value={claim.status} />
              <span className="text-sm text-muted-foreground">Amount {inr(claim.amount, { decimals: 2 })}</span>
            </div>
            <div className="divide-y rounded-lg border text-sm">
              <DetailRow label="Employee" value={`${claim.employeeName} · ${claim.employeeCode}`} />
              <DetailRow label="Expense date" value={fmtDate(claim.expenseDate)} />
              <DetailRow label="Created" value={fmtDateTime(claim.createdAt)} />
              {claim.description && <DetailRow label="Description" value={claim.description} />}
              {claim.receiptName && <DetailRow label="Receipt" value={claim.receiptName} />}
              <DetailRow label="Reviewer" value={claim.approverEmail ?? "—"} />
              {claim.reviewNote && <DetailRow label="Review note" value={claim.reviewNote} />}
              {claim.decidedAt && <DetailRow label="Decided" value={fmtDateTime(claim.decidedAt)} />}
              {claim.reimbursedAt && <DetailRow label="Reimbursed" value={fmtDateTime(claim.reimbursedAt)} />}
            </div>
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
