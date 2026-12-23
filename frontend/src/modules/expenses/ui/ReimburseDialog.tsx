"use client";

// Expenses -- reimbursement confirm dialog.
//
// Records that the reimbursement was paid outside the product (bank transfer,
// cash, or exit settlement). The historical payroll hand-off fields are no
// longer offered: nothing in payroll consumed them.
import { Banknote } from "lucide-react";
import type { ExpenseClaimDTO } from "@/modules/expenses/types";
import { inr } from "@/shared/utils/format";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { MutButton } from "@/components/shared/MutButton";

export function ReimburseDialog({
  claim,
  open,
  onOpenChange,
  loading,
  onConfirm,
}: {
  claim: ExpenseClaimDTO | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  loading: boolean;
  onConfirm: () => void;
}) {
  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        if (!next && loading) return;
        onOpenChange(next);
      }}
    >
      <DialogContent className="sm:max-w-md">
        {open && claim && (
          <ReimburseForm claim={claim} loading={loading} onConfirm={onConfirm} onCancel={() => onOpenChange(false)} />
        )}
      </DialogContent>
    </Dialog>
  );
}

function ReimburseForm({
  claim,
  loading,
  onConfirm,
  onCancel,
}: {
  claim: ExpenseClaimDTO;
  loading: boolean;
  onConfirm: () => void;
  onCancel: () => void;
}) {
  return (
    <>
      <DialogHeader>
        <DialogTitle>Record reimbursement</DialogTitle>
        <DialogDescription>
          Marks {inr(claim.amount, { decimals: 2 })} as paid back to {claim.employeeName || "the employee"}.
        </DialogDescription>
      </DialogHeader>

      <div className="rounded-lg border bg-muted/30 px-3 py-2 text-sm">
        <p className="font-medium">{claim.title}</p>
        <p className="text-xs text-muted-foreground">
          Approved{claim.approverEmail ? ` by ${claim.approverEmail}` : ""} · {inr(claim.amount, { decimals: 2 })}
        </p>
      </div>

      <DialogFooter>
        <Button variant="outline" disabled={loading} onClick={onCancel}>
          Cancel
        </Button>
        <MutButton loading={loading} onClick={onConfirm}>
          <Banknote className="mr-1.5 h-4 w-4" aria-hidden="true" /> Mark reimbursed
        </MutButton>
      </DialogFooter>
    </>
  );
}
