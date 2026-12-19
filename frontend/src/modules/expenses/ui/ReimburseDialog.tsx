"use client";

// Expenses -- finance hand-off dialog (issue #115).
//
// Replaces the plain "mark reimbursed" confirm: finance records whether the
// payout rides the payroll run and for which month. The flag is stored on the
// claim; the payroll run does not consume it yet (documented in
// docs/modules/expenses.md).
import { useState } from "react";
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
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { MutButton } from "@/components/shared/MutButton";
import { payrollMonthOptions } from "@/modules/expenses/services/expense-policy";

export interface ReimburseDecision {
  includeInPayroll: boolean;
  payrollMonth?: string;
}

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
  onConfirm: (decision: ReimburseDecision) => void;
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
  onConfirm: (decision: ReimburseDecision) => void;
  onCancel: () => void;
}) {
  const months = payrollMonthOptions();
  const [includeInPayroll, setIncludeInPayroll] = useState(false);
  const [payrollMonth, setPayrollMonth] = useState(months[0]?.value ?? "");
  const monthMissing = includeInPayroll && !payrollMonth;

  return (
    <>
      <DialogHeader>
        <DialogTitle>Record reimbursement</DialogTitle>
        <DialogDescription>
          Marks {inr(claim.amount, { decimals: 2 })} as paid back to {claim.employeeName || "the employee"}.
        </DialogDescription>
      </DialogHeader>

      <div className="space-y-4">
        <div className="rounded-lg border bg-muted/30 px-3 py-2 text-sm">
          <p className="font-medium">{claim.title}</p>
          <p className="text-xs text-muted-foreground">
            Approved{claim.approverEmail ? ` by ${claim.approverEmail}` : ""} · {inr(claim.amount, { decimals: 2 })}
          </p>
        </div>

        <div className="flex items-center justify-between gap-4 rounded-lg border px-3 py-2.5">
          <div className="space-y-0.5">
            <Label htmlFor="reimburse-payroll">Include in payroll</Label>
            <p className="text-xs text-muted-foreground">
              The payout is settled through the payroll run instead of a direct transfer.
            </p>
          </div>
          <Switch id="reimburse-payroll" checked={includeInPayroll} onCheckedChange={setIncludeInPayroll} />
        </div>

        {includeInPayroll && (
          <div className="space-y-1.5">
            <Label htmlFor="reimburse-month">Payroll month</Label>
            <Select value={payrollMonth} onValueChange={setPayrollMonth}>
              <SelectTrigger id="reimburse-month" className="w-full">
                <SelectValue placeholder="Pick the payroll month" />
              </SelectTrigger>
              <SelectContent>
                {months.map((month) => (
                  <SelectItem key={month.value} value={month.value}>
                    {month.label}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            <p className="text-xs text-muted-foreground">
              Stored on the claim for the payroll run; it is not deducted automatically yet.
            </p>
          </div>
        )}
      </div>

      <DialogFooter>
        <Button variant="outline" disabled={loading} onClick={onCancel}>
          Cancel
        </Button>
        <MutButton
          loading={loading}
          disabled={monthMissing}
          onClick={() =>
            onConfirm({ includeInPayroll, payrollMonth: includeInPayroll ? payrollMonth : undefined })
          }
        >
          <Banknote className="mr-1.5 h-4 w-4" aria-hidden="true" /> Mark reimbursed
        </MutButton>
      </DialogFooter>
    </>
  );
}
