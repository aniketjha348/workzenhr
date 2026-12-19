"use client";

// Record the actual bank payment for an APPROVED payroll run.
//
// Backend: POST /api/v1/tenant/payroll/runs/{id}/record-payment
//   body { date?, reference?, failures?: [{ employeeId, reason }],
//          holds?: [{ employeeId, reason }] }
//   → { runId, date, reference, paid, failed, skipped, recordedFailures,
//       held, recordedHolds }
// Permission: payroll:process. The run must still be APPROVED (recording the
// bank outcome is the step *before* marking the run paid).
//
// Semantics mirrored from `PayrollRunServiceImpl#recordBankPayment`: every
// payable payslip is marked PAID with the date/reference; a row set to Failed
// is marked FAILED with its reason; a row set to Hold is marked HELD with its
// reason (issue #106) and stays out of the bank advice without pretending the
// bank rejected it. Already-paid payslips and zero/negative net rows are
// skipped. Negative-net rows are shown separately: the bank advice never pays
// them, and their consent is captured at approval.

import { useEffect, useMemo, useState } from "react";
import { useInfiniteQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate, inr, todayStr } from "@/shared/utils/format";
import { FormDialog } from "@/components/shared/FormDialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import type { PayrollRunDTO, PayslipDTO } from "../types";

interface RunPayslipsPage {
  run: PayrollRunDTO;
  payslips: PayslipDTO[];
  totalPayslips: number;
  page: number;
  pageSize: number;
}

const PAYMENT_PAYSLIPS_PAGE_SIZE = 100;
const EMPTY_PAYSLIPS: PayslipDTO[] = [];

function flattenPaymentPayslips(pages: RunPayslipsPage[] | undefined): PayslipDTO[] {
  if (!pages) return [];
  return pages.flatMap((p) => p.payslips ?? []);
}

interface RecordPaymentResult {
  runId: string;
  date: string | null;
  reference: string | null;
  paid: number;
  failed: number;
  skipped: number;
  recordedFailures: { employeeId: string; reason: string | null }[];
  held?: number;
  recordedHolds?: { employeeId: string; reason: string | null }[];
}

type Disposition = "hold" | "fail";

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
  const [dispositions, setDispositions] = useState<Record<string, Disposition>>({});
  const [reasons, setReasons] = useState<Record<string, string>>({});

  // Dirty baseline: snapshot as the dialog opens (date defaults to today;
  // success clears reference/dispositions, so leftovers must not re-prompt).
  const [baseline, setBaseline] = useState("");
  const seedKey = open ? "open" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) setBaseline(JSON.stringify({ date, reference, dispositions, reasons }));
  }
  const dirty = baseline !== "" && JSON.stringify({ date, reference, dispositions, reasons }) !== baseline;

  // PAY-UI-01: load EVERY payslip page of the run before recording payment so
  // an employee beyond the first page can never be marked PAID unseen.
  const allPayslipsQ = useInfiniteQuery({
    queryKey: ["payroll", "run", run.id, "payment-payslips"],
    queryFn: ({ pageParam }) =>
      api.get<RunPayslipsPage>(
        `/api/v1/tenant/payroll/runs/${run.id}?page=${pageParam}&pageSize=${PAYMENT_PAYSLIPS_PAGE_SIZE}`
      ),
    initialPageParam: 1,
    getNextPageParam: (last) => {
      const page = last.page ?? 1;
      const pageSize = last.pageSize ?? PAYMENT_PAYSLIPS_PAGE_SIZE;
      return pageSize > 0 && page * pageSize < (last.totalPayslips ?? 0) ? page + 1 : undefined;
    },
    enabled: open,
  });
  const { hasNextPage, isFetchingNextPage, isFetchNextPageError, isError: payslipsError, fetchNextPage } = allPayslipsQ;
  useEffect(() => {
    if (open && hasNextPage && !isFetchingNextPage && !isFetchNextPageError && !payslipsError) {
      void fetchNextPage();
    }
  }, [open, hasNextPage, isFetchingNextPage, isFetchNextPageError, payslipsError, fetchNextPage]);
  const flattened = useMemo(() => flattenPaymentPayslips(allPayslipsQ.data?.pages), [allPayslipsQ.data]);
  const loadedAll = !!allPayslipsQ.data && !hasNextPage && !isFetchingNextPage;
  // While the full run is still loading (or failed) never fall back to a
  // partial page: the merged page data is the only trustworthy population.
  const fullPayslips = loadedAll ? flattened : EMPTY_PAYSLIPS;
  const payable = useMemo(
    () => fullPayslips.filter((p) => p.net != null && Number(p.net) > 0),
    [fullPayslips]
  );
  const negativeNet = useMemo(
    () => fullPayslips.filter((p) => p.net != null && Number(p.net) < 0),
    [fullPayslips]
  );
  const reviewedEmployeeIds = useMemo(
    () => payable.filter((p) => p.paymentStatus !== "PAID").map((p) => p.employeeId),
    [payable]
  );
  const heldRows = Object.entries(dispositions).filter(([, value]) => value === "hold");
  const failedRows = Object.entries(dispositions).filter(([, value]) => value === "fail");
  const heldTotal = payable
    .filter((p) => dispositions[p.employeeId] === "hold")
    .reduce((sum, p) => sum + Number(p.net), 0);
  const failedTotal = payable
    .filter((p) => dispositions[p.employeeId] === "fail")
    .reduce((sum, p) => sum + Number(p.net), 0);

  const mutation = useMutation({
    mutationFn: () =>
      api.post<RecordPaymentResult>(`/api/v1/tenant/payroll/runs/${run.id}/record-payment`, {
        date: date || null,
        reference: reference.trim() || null,
        failures: failedRows.map(([employeeId]) => ({
          employeeId,
          reason: reasons[employeeId]?.trim() || null,
        })),
        holds: heldRows.map(([employeeId]) => ({
          employeeId,
          reason: reasons[employeeId]?.trim() || null,
        })),
        reviewedEmployeeIds,
      }),
    onSuccess: (result) => {
      const parts = [`${result.paid} paid`];
      if (result.failed > 0) parts.push(`${result.failed} failed`);
      if ((result.held ?? 0) > 0) parts.push(`${result.held} held`);
      if (result.skipped > 0) parts.push(`${result.skipped} skipped`);
      toast.success(`Bank payment recorded — ${parts.join(" · ")}.`);
      void qc.invalidateQueries({ queryKey: ["payroll"] });
      setDispositions({});
      setReasons({});
      setReference("");
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const setDisposition = (employeeId: string, value: string) => {
    setDispositions((current) => {
      const next = { ...current };
      if (value === "hold" || value === "fail") next[employeeId] = value;
      else delete next[employeeId];
      return next;
    });
  };

  const setReason = (employeeId: string, reason: string) => {
    setReasons((current) => ({ ...current, [employeeId]: reason }));
  };

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title="Record bank payment"
      description="Record the executed bank transfer for this run. Each payable row is marked PAID with the date and reference below unless you set it to Hold (defer without a bank failure) or Failed (bank rejected it). Mark the run paid after the bank file is settled."
      maxWidth="2xl"
      className="max-h-[85vh] overflow-y-auto"
      dirty={dirty}
      submitting={mutation.isPending}
      footer={
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={payable.length === 0 || !loadedAll || allPayslipsQ.isError}>Record payment</FormDialog.Submit>
        </FormDialog.Footer>
      }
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
            Payable payslips ({loadedAll ? payable.length : "…"})
          </p>
          <p className="text-xs text-muted-foreground">
            {heldRows.length === 0 && failedRows.length === 0
              ? "All rows will be marked paid."
              : [
                  failedRows.length > 0 ? `${failedRows.length} failed · ${inr(failedTotal)}` : null,
                  heldRows.length > 0 ? `${heldRows.length} held · ${inr(heldTotal)}` : null,
                ].filter(Boolean).join(" · ")}
          </p>
        </div>

        {allPayslipsQ.isLoading || (!loadedAll && !allPayslipsQ.isError) ? (
          <p className="rounded-lg border p-3 text-sm text-muted-foreground">
            Loading every payslip in this run ({flattened.length} loaded so far)…
          </p>
        ) : allPayslipsQ.isError || isFetchNextPageError ? (
          <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-danger/30 p-3 text-sm text-danger">
            <span>Could not load every payslip in this run. Retry before recording payment.</span>
            <Button
              type="button"
              variant="outline"
              size="sm"
              onClick={() => void (isFetchNextPageError ? fetchNextPage() : allPayslipsQ.refetch())}
            >
              Retry
            </Button>
          </div>
        ) : payable.length === 0 ? (
          <p className="rounded-lg border p-3 text-sm text-muted-foreground">
            This run has no payable payslips (zero or negative net). Nothing to record.
          </p>
        ) : (
          <div className="max-h-72 divide-y overflow-y-auto rounded-lg border">
            {payable.map((p) => {
              const disposition = dispositions[p.employeeId];
              const alreadyPaid = p.paymentStatus === "PAID";
              return (
                <div key={p.employeeId} className="space-y-2 p-2.5">
                  <div className="flex flex-wrap items-center gap-2.5">
                    <label htmlFor={`disposition-${p.employeeId}`} className="min-w-0 flex-1 cursor-pointer text-sm">
                      <span className="font-medium">{p.employeeName ?? p.employeeId}</span>
                      <span className="ml-1.5 text-xs text-muted-foreground">
                        {p.employeeCode ?? ""} · {inr(p.net)}
                      </span>
                    </label>
                    {alreadyPaid ? (
                      <span className="text-xs text-muted-foreground">
                        Already paid{p.paymentDate ? ` ${fmtDate(p.paymentDate)}` : ""}
                      </span>
                    ) : (
                      <Select
                        value={disposition ?? "pay"}
                        onValueChange={(value) => setDisposition(p.employeeId, value)}
                      >
                        <SelectTrigger id={`disposition-${p.employeeId}`} className="h-8 w-32" aria-label={`Payment outcome for ${p.employeeName ?? p.employeeId}`}>
                          <SelectValue />
                        </SelectTrigger>
                        <SelectContent>
                          <SelectItem value="pay">Pay</SelectItem>
                          <SelectItem value="hold">Hold</SelectItem>
                          <SelectItem value="fail">Failed</SelectItem>
                        </SelectContent>
                      </Select>
                    )}
                  </div>
                  {disposition && !alreadyPaid && (
                    <Input
                      aria-label={`${disposition === "hold" ? "Hold" : "Failure"} reason for ${p.employeeName ?? p.employeeId}`}
                      value={reasons[p.employeeId] ?? ""}
                      maxLength={200}
                      placeholder={disposition === "hold"
                        ? "Reason (e.g. awaiting bank details)"
                        : "Reason (e.g. invalid account number)"}
                      onChange={(event) => setReason(p.employeeId, event.target.value)}
                    />
                  )}
                </div>
              );
            })}
          </div>
        )}

        {negativeNet.length > 0 && (
          <p className="rounded-lg border border-warning/30 bg-warning-subtle p-3 text-xs text-warning-foreground dark:text-warning">
            {negativeNet.length} employee{negativeNet.length === 1 ? "" : "s"} with negative net
            {" "}({negativeNet.map((p) => p.employeeName ?? p.employeeId).join(", ")}) are not paid by the
            bank advice; their consent is recorded at approval.
          </p>
        )}
      </div>
    </FormDialog>
  );
}
