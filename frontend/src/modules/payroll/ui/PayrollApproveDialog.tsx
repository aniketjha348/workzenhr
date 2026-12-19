"use client";

// Payroll run cockpit — approval dialog with explicit consent (issue #106).
//
// Approval is the last reversible step before money moves, so the dialog
// loads the validation report and shows every blocker first. Negative-net
// employees need per-employee consent (each checkbox is one employee), and
// any other blocker needs one review acknowledgment. The backend keeps its
// own guards (maker-checker, statutory sign-off); this only prevents
// approving a run you have not seen the problems of.

import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { AlertTriangle, CheckCircle2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { PayrollRunDTO, PayrollValidationReportDTO } from "@/modules/payroll/types";
import { inr } from "@/shared/utils/format";
import { periodLabel } from "@/shared/utils/date-utils";
import { FormDialog } from "@/components/shared/FormDialog";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Checkbox } from "@/components/ui/checkbox";
import { Label } from "@/components/ui/label";

export function PayrollApproveDialog({
  run,
  open,
  onOpenChange,
  employeeNameById,
  busy,
  onConfirm,
}: {
  run: PayrollRunDTO;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  employeeNameById?: ReadonlyMap<string, string>;
  busy: boolean;
  onConfirm: (negativeNetConsentEmployeeIds: string[]) => Promise<void>;
}) {
  const [consented, setConsented] = useState<Set<string>>(new Set());
  const [reviewed, setReviewed] = useState(false);
  // Reset consent each time the dialog opens (same seed pattern as the
  // record-payment dialog) so a previous acknowledgment never carries over.
  const [seeded, setSeeded] = useState<string | null>(null);
  const seedKey = open ? "open" : null;
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setConsented(new Set());
      setReviewed(false);
    }
  }

  const { data, error, isLoading, isError, refetch } = useQuery({
    queryKey: ["payroll", "run", run.id, "validation-report"],
    queryFn: () => api.get<PayrollValidationReportDTO>(`/api/v1/tenant/payroll/runs/${run.id}/validation-report`),
    enabled: open,
    retry: false,
  });

  const issues = [...(data?.errors ?? []), ...(data?.warnings ?? [])];
  const negativeNetIds = Array.from(new Set([
    ...(data?.negativeNetEmployeeIds ?? []),
    ...issues.filter((issue) => issue.code === "NEGATIVE_NET" && issue.employeeId)
      .map((issue) => issue.employeeId as string),
  ]));
  const otherBlockers = issues.filter((issue) => issue.code !== "NEGATIVE_NET");
  const allNegativeNetConsented = negativeNetIds.every((id) => consented.has(id));
  const blocked = isError || !data
    || !allNegativeNetConsented
    || (otherBlockers.length > 0 && !reviewed);

  const toggleConsent = (employeeId: string) => {
    setConsented((current) => {
      const next = new Set(current);
      if (next.has(employeeId)) next.delete(employeeId);
      else next.add(employeeId);
      return next;
    });
  };

  const employeeLabel = (employeeId: string) => employeeNameById?.get(employeeId) ?? employeeId;

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title={`Approve the ${periodLabel(run.periodMonth, run.periodYear)} payroll run?`}
      description={`${run.employeeCount} employees · Net total ${inr(run.totalNet)}. Approval is recorded against your name.`}
      maxWidth="2xl"
      className="max-h-[85vh] overflow-y-auto"
      submitting={busy}
      submitLabel="Approve run"
      footer={
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={blocked} loading={busy}>Approve run</FormDialog.Submit>
        </FormDialog.Footer>
      }
      onSubmit={async () => {
        await onConfirm(negativeNetIds.filter((employeeId) => consented.has(employeeId)));
        onOpenChange(false);
      }}
    >
      {isLoading ? (
        <div className="h-24 animate-pulse rounded-lg border bg-muted/30" />
      ) : isError ? (
        <InlineErrorMessage
          message="Couldn't load the pre-flight checks for this run."
          error={error}
          onRetry={() => void refetch()}
        />
      ) : issues.length === 0 ? (
        <Alert variant="success">
          <CheckCircle2 />
          <AlertTitle>No blockers found</AlertTitle>
          <AlertDescription>The pre-flight checks passed for every payslip in this run.</AlertDescription>
        </Alert>
      ) : (
        <div className="space-y-4">
          {negativeNetIds.length > 0 && (
            <div className="space-y-2">
              <Alert variant="warning">
                <AlertTriangle />
                <AlertTitle>Negative net pay needs consent</AlertTitle>
                <AlertDescription>
                  These employees owe the company this period. Tick each one to confirm you approve
                  the deduction; the bank advice will not pay them.
                </AlertDescription>
              </Alert>
              <ul className="divide-y rounded-lg border">
                {negativeNetIds.map((employeeId) => {
                  const issue = issues.find((item) => item.employeeId === employeeId && item.code === "NEGATIVE_NET");
                  return (
                    <li key={employeeId} className="flex items-start gap-2.5 px-3 py-2.5 text-sm">
                      <Checkbox
                        id={`negative-net-${employeeId}`}
                        checked={consented.has(employeeId)}
                        onCheckedChange={() => toggleConsent(employeeId)}
                      />
                      <div className="min-w-0 flex-1">
                        <Label htmlFor={`negative-net-${employeeId}`} className="font-medium">
                          {employeeLabel(employeeId)}
                        </Label>
                        <p className="text-xs text-muted-foreground">{issue?.message ?? "Net pay is negative."}</p>
                      </div>
                    </li>
                  );
                })}
              </ul>
            </div>
          )}

          {otherBlockers.length > 0 && (
            <div className="space-y-2">
              <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
                Other blockers ({otherBlockers.length})
              </p>
              <ul className="divide-y rounded-lg border">
                {otherBlockers.map((issue, index) => (
                  <li key={`${issue.employeeId ?? "run"}-${issue.code ?? "issue"}-${index}`}
                    className="flex flex-wrap items-start gap-2 px-3 py-2.5 text-sm">
                    <Badge variant="outline" className="bg-danger-subtle text-danger dark:bg-danger-subtle dark:text-danger">
                      {issue.code ?? "ISSUE"}
                    </Badge>
                    <span className="min-w-0 flex-1">
                      {issue.employeeId ? `${employeeLabel(issue.employeeId)}: ` : ""}
                      {issue.message ?? "Validation issue"}
                    </span>
                  </li>
                ))}
              </ul>
              <div className="flex items-start gap-2.5 rounded-lg border p-3">
                <Checkbox id="reviewed-blockers" checked={reviewed} onCheckedChange={(value) => setReviewed(value === true)} />
                <Label htmlFor="reviewed-blockers" className="text-sm font-normal leading-5">
                  I reviewed these blockers and still want to approve this run.
                </Label>
              </div>
            </div>
          )}
        </div>
      )}
    </FormDialog>
  );
}
