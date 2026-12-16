"use client";

// Record the actual bank payment for an APPROVED payroll run.
//
// Backend: POST /api/v1/tenant/payroll/runs/{id}/record-payment
//   body { date?, reference?, failures?: [{ employeeId, reason }] }
//   → { runId, date, reference, paid, failed, skipped, recordedFailures }
// Permission: payroll:process. The run must still be APPROVED (recording the
// bank outcome is the step *before* marking the run paid).
//
// Semantics mirrored from `PayrollRunServiceImpl#recordBankPayment`: every
// payable payslip is marked PAID with the date/reference; employees listed as
// failures are marked FAILED with the reason instead; already-paid payslips
// and zero/negative net rows are skipped. This is what makes per-payslip
// payment status (and the bank-advice workflow) usable from the UI.

import { useMemo, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate, inr, todayStr } from "@/shared/utils/format";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import type { PayrollRunDTO, PayslipDTO } from "../types";

interface RecordPaymentResult {
  runId: string;
  date: string | null;
  reference: string | null;
  paid: number;
  failed: number;
  skipped: number;
  recordedFailures: { employeeId: string; reason: string | null }[];
}

export function RecordPaymentDialog({
  run,
  payslips,
  open,
  onOpenChange,
}: {
  run: PayrollRunDTO;
  payslips: PayslipDTO[];
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const qc = useQueryClient();
  const [date, setDate] = useState(todayStr());
  const [reference, setReference] = useState("");
  const [failures, setFailures] = useState<Record<string, string>>({});

  // Dirty baseline: snapshot as the dialog opens (date defaults to today;
  // success clears reference/failures, so leftovers must not re-prompt).
  const [baseline, setBaseline] = useState("");
  const seedKey = open ? "open" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) setBaseline(JSON.stringify({ date, reference, failures }));
  }
  const dirty = baseline !== "" && JSON.stringify({ date, reference, failures }) !== baseline;

  const payable = useMemo(
    () => payslips.filter((p) => p.net != null && Number(p.net) > 0),
    [payslips]
  );
  const failedCount = Object.keys(failures).length;
  const failedTotal = payable
    .filter((p) => failures[p.employeeId] !== undefined)
    .reduce((sum, p) => sum + Number(p.net), 0);

  const mutation = useMutation({
    mutationFn: () =>
      api.post<RecordPaymentResult>(`/api/v1/tenant/payroll/runs/${run.id}/record-payment`, {
        date: date || null,
        reference: reference.trim() || null,
        failures: Object.entries(failures).map(([employeeId, reason]) => ({
          employeeId,
          reason: reason.trim() || null,
        })),
      }),
    onSuccess: (result) => {
      const parts = [`${result.paid} paid`];
      if (result.failed > 0) parts.push(`${result.failed} failed`);
      if (result.skipped > 0) parts.push(`${result.skipped} skipped`);
      toast.success(`Bank payment recorded — ${parts.join(" · ")}.`);
      void qc.invalidateQueries({ queryKey: ["payroll"] });
      setFailures({});
      setReference("");
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const toggleFailure = (employeeId: string) => {
    setFailures((current) => {
      if (Object.prototype.hasOwnProperty.call(current, employeeId)) {
        const next = { ...current };
        delete next[employeeId];
        return next;
      }
      return { ...current, [employeeId]: "" };
    });
  };

  const setReason = (employeeId: string, reason: string) => {
    setFailures((current) =>
      Object.prototype.hasOwnProperty.call(current, employeeId)
        ? { ...current, [employeeId]: reason }
        : current
    );
  };

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title="Record bank payment"
      description="Record the executed bank transfer for this run. Every payable payslip is marked PAID with the date and reference below; tick an employee to record a failed transfer with its reason instead. Mark the run paid after the bank file is settled."
      maxWidth="2xl"
      className="max-h-[85vh] overflow-y-auto"
      dirty={dirty}
      submitting={mutation.isPending}
      onSubmit={() => mutation.mutate()}
    >

        <div className="grid gap-3 sm:grid-cols-2">
          <div className="space-y-1.5">
            <Label htmlFor="payment-date">Payment date</Label>
            <Input
              id="payment-date"
              type="date"
              value={date}
              max={todayStr()}
              onChange={(event) => setDate(event.target.value)}
            />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="payment-reference">Bank reference (UTR)</Label>
            <Input
              id="payment-reference"
              value={reference}
              maxLength={64}
              placeholder="e.g. HDFCN1234567890"
              onChange={(event) => setReference(event.target.value)}
            />
          </div>
        </div>

        <div className="space-y-2">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
              Payable payslips ({payable.length})
            </p>
            <p className="text-xs text-muted-foreground">
              {failedCount === 0
                ? "All rows will be marked paid."
                : `${failedCount} marked failed · ${inr(failedTotal)}`}
            </p>
          </div>

          {payable.length === 0 ? (
            <p className="rounded-lg border p-3 text-sm text-muted-foreground">
              This run has no payable payslips (zero or negative net). Nothing to record.
            </p>
          ) : (
            <div className="max-h-72 divide-y overflow-y-auto rounded-lg border">
              {payable.map((p) => {
                const failed = Object.prototype.hasOwnProperty.call(failures, p.employeeId);
                return (
                  <div key={p.employeeId} className="space-y-2 p-2.5">
                    <div className="flex flex-wrap items-center gap-2.5">
                      <input
                        id={`failed-${p.employeeId}`}
                        type="checkbox"
                        className="h-4 w-4 accent-primary"
                        checked={failed}
                        onChange={() => toggleFailure(p.employeeId)}
                      />
                      <label
                        htmlFor={`failed-${p.employeeId}`}
                        className="min-w-0 flex-1 cursor-pointer text-sm"
                      >
                        <span className="font-medium">{p.employeeName ?? p.employeeId}</span>
                        <span className="ml-1.5 text-xs text-muted-foreground">
                          {p.employeeCode ?? ""} · {inr(p.net)}
                        </span>
                      </label>
                      <span className="text-xs text-muted-foreground">
                        {p.paymentStatus === "PAID"
                          ? `Already paid${p.paymentDate ? ` ${fmtDate(p.paymentDate)}` : ""}`
                          : failed
                            ? "Will be marked FAILED"
                            : "Will be marked PAID"}
                      </span>
                    </div>
                    {failed && (
                      <Input
                        aria-label={`Failure reason for ${p.employeeName ?? p.employeeId}`}
                        value={failures[p.employeeId] ?? ""}
                        maxLength={200}
                        placeholder="Reason (e.g. invalid account number)"
                        onChange={(event) => setReason(p.employeeId, event.target.value)}
                      />
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </div>

        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={payable.length === 0}>Record payment</FormDialog.Submit>
        </FormDialog.Footer>
    </FormDialog>
  );
}
