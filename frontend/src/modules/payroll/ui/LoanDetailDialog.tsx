"use client";

// Loans - loan detail dialog with EMI schedule. Split from LoansTab.tsx
// (behavior-preserving).
import { useState } from "react";
import type { EmployeeLoanDetailDTO } from "@/modules/payroll/types";
import { inr } from "@/shared/utils/format";
import { periodLabel } from "@/shared/utils/date-utils";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";

export function LoanDetailDialog({
  detail,
  loading,
  error,
  canApprove,
  canProcess,
  approving,
  cancelling,
  settling,
  onApprove,
  onCancel,
  onSettle,
  onClose,
}: {
  detail: EmployeeLoanDetailDTO | undefined;
  loading: boolean;
  error?: string;
  canApprove: boolean;
  canProcess: boolean;
  approving: boolean;
  cancelling: boolean;
  settling: boolean;
  onApprove: () => void;
  onCancel: () => void;
  onSettle: (recoveredAmount: number, note: string) => void;
  onClose: () => void;
}) {
  // The dialog stays mounted with `detail` undefined while the query is off;
  // Radix open is driven by the presence of a detail row or a pending load.
  const open = !!detail || loading || !!error;
  const [settleAmount, setSettleAmount] = useState("");
  const [settleNote, setSettleNote] = useState("");
  const [confirmSettle, setConfirmSettle] = useState(false);
  const [confirmCancel, setConfirmCancel] = useState(false);

  const parsedSettleAmount = settleAmount.trim() === "" ? NaN : Number(settleAmount);
  const settleValid = settleAmount.trim() !== "" && Number.isFinite(parsedSettleAmount) && parsedSettleAmount >= 0;

  return (
    <>
    <Dialog open={open} onOpenChange={(next) => !next && onClose()}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>
            {detail ? `${detail.employeeName} · ${detail.kind}` : "Loan"}
            {detail && <span className="ml-2 align-middle"><StatusBadge value={detail.status} /></span>}
          </DialogTitle>
          <DialogDescription>
            {detail
              ? `Principal ${inr(detail.principal)} · EMI ${inr(detail.emiAmount)} · ${detail.tenureMonths} months · outstanding ${inr(detail.outstandingPrincipal)}`
              : "Loading loan…"}
          </DialogDescription>
        </DialogHeader>

        {error ? (
          <InlineErrorMessage message={error} />
        ) : loading || !detail ? (
          <div className="h-40 animate-pulse rounded-lg border bg-muted/30" />
        ) : (
          <div className="space-y-4">
            <div className="overflow-x-auto rounded-lg border">
              <table className="w-full text-sm">
                <thead className="bg-muted/50 text-xs uppercase tracking-wide text-muted-foreground">
                  <tr>
                    <th scope="col" className="px-3 py-2 text-left">Period</th>
                    <th scope="col" className="px-3 py-2 text-right">Principal</th>
                    <th scope="col" className="px-3 py-2 text-right">Interest</th>
                    <th scope="col" className="px-3 py-2 text-right">EMI</th>
                    <th scope="col" className="px-3 py-2 text-left">Status</th>
                  </tr>
                </thead>
                <tbody>
                  {detail.installments.map((i) => (
                    <tr key={i.id} className="border-t">
                      <td className="px-3 py-1.5">{periodLabel(i.periodMonth, i.periodYear)}</td>
                      <td className="px-3 py-1.5 text-right tabular-nums">{inr(i.principalPortion)}</td>
                      <td className="px-3 py-1.5 text-right tabular-nums">{inr(i.interestPortion)}</td>
                      <td className="px-3 py-1.5 text-right tabular-nums">{inr(i.amount)}</td>
                      <td className="px-3 py-1.5 text-xs text-muted-foreground">{i.status}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <p className="text-xs text-muted-foreground">
              Recovered so far {inr(detail.recoveredAmount ?? 0)} · pending {detail.pendingCount ?? 0} installment(s).
              EMI is deducted from payroll as “other deductions” and recorded here when the run is marked paid.
            </p>

            {detail.status === "ACTIVE" && canApprove && (
              <>
                <div className="grid gap-2 rounded-lg border p-3 sm:grid-cols-[1fr_2fr_auto]">
                  <Input
                    type="number"
                    min={0}
                    placeholder="Recovered ₹"
                    aria-label="Settled amount recovered"
                    value={settleAmount}
                    onChange={(e) => setSettleAmount(e.target.value)}
                  />
                  <Input
                    placeholder="Settlement note (exit, write-off…)"
                    aria-label="Settlement note"
                    value={settleNote}
                    onChange={(e) => setSettleNote(e.target.value)}
                  />
                  <MutButton
                    variant="outline"
                    loading={settling}
                    disabled={!settleValid}
                    onClick={() => setConfirmSettle(true)}
                  >
                    Settle
                  </MutButton>
                </div>
                {!settleValid && (
                  <p className="text-xs text-muted-foreground">
                    Enter a valid settled amount to enable settlement — type 0 to write off ₹0.
                  </p>
                )}
              </>
            )}
          </div>
        )}

        <DialogFooter>
          {detail?.status === "PENDING_APPROVAL" && canApprove && (
            <MutButton loading={approving} onClick={onApprove}>
              Approve
            </MutButton>
          )}
          {detail && (detail.status === "PENDING_APPROVAL" || detail.status === "ACTIVE") && canProcess && (
            <MutButton variant="outline" loading={cancelling} onClick={() => setConfirmCancel(true)}>
              Cancel loan
            </MutButton>
          )}
          <Button variant="ghost" onClick={onClose}>
            Close
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>

    <ConfirmDialog
      open={confirmSettle}
      onOpenChange={setConfirmSettle}
      title="Settle this loan?"
      description={
        detail
          ? settleValid && parsedSettleAmount === 0
            ? `Settle for ${inr(0)} recovered against ${inr(detail.outstandingPrincipal)} outstanding? This will write off ₹0 and close the loan with the remaining outstanding unrecovered. This cannot be undone.`
            : settleValid
              ? `Settle for ${inr(parsedSettleAmount)} recovered against ${inr(detail.outstandingPrincipal)} outstanding? This closes the loan. This cannot be undone.`
              : ""
          : ""
      }
      confirmLabel={settleValid && parsedSettleAmount === 0 ? "Write off ₹0 and settle" : "Settle loan"}
      destructive={settleValid && parsedSettleAmount === 0}
      onConfirm={() => {
        if (settleValid) onSettle(parsedSettleAmount, settleNote.trim());
      }}
    />

    <ConfirmDialog
      open={confirmCancel}
      onOpenChange={setConfirmCancel}
      title="Cancel this loan?"
      description={
        detail
          ? `Cancel ${detail.employeeName}'s ${detail.kind.toLowerCase()}? Outstanding ${inr(detail.outstandingPrincipal)} will no longer be recoverable through payroll. This is irreversible and cannot be undone.`
          : ""
      }
      confirmLabel="Cancel loan"
      destructive
      onConfirm={() => onCancel()}
    />
    </>
  );
}
