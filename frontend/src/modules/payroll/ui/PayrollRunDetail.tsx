"use client";

// Payroll runs - run detail view. Split from PayrollRuns.tsx
// (behavior-preserving): status stepper/actions, payslips table and exports.
import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import {
  AlertTriangle, Banknote, CheckCircle2, ChevronLeft, Download, Lock, RefreshCw, RotateCcw, Send, Trash2,
} from "lucide-react";
import { api, ApiClientError } from "@/shared/middleware/client-api.client";
import { useTenantSession } from "@/modules/auth/services/session-store.client";
import type { PayrollRunDTO, PayslipDTO } from "@/modules/payroll/types";
import { fmtDate, inr } from "@/shared/utils/format";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { MutButton } from "@/components/shared/MutButton";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { periodLabel } from "@/shared/utils/date-utils";
import { PayslipModal } from "./PayslipModal";
import { ArrearsBadge } from "./PayslipArrears";
import { LopInputs, toLopMap, type LopEntry } from "./PayrollLopInputs";
import { PayrollRunSummary, STEPS } from "./PayrollRunSummary";
import { exportBankAdvice, exportCsv, exportEcr, exportEsi, exportPt } from "./PayrollRunExports";
import { RunValidationPanel } from "./PayrollRunValidation";
import { loadPayGroups, PAY_GROUPS_QUERY_KEY } from "./PayGroupsTab";
import { ContractorGenerateButton } from "./ContractorsTab";
import { PayrollJournalPanel } from "./PayrollJournalPanel";
import { RecordPaymentDialog } from "./RecordPaymentDialog";

const EMPTY_PAYSLIP_ROWS: PayslipDTO[] = [];
const payslipRowKey = (p: PayslipDTO) => p.id;

// Deps audit: buildPayslipColumns captures only its `onView` argument,
// which callers pass as the guaranteed-stable setPayslip setter; every
// other render references only module imports (UserAvatar, inr, Button).
function buildPayslipColumns(onView: (p: PayslipDTO) => void): Column<PayslipDTO>[] {
  return [
    { key: "code", header: "Code", render: (p) => <span className="text-muted-foreground">{p.employeeCode}</span> },
    {
      key: "employee",
      header: "Employee",
      render: (p) => (
        <div className="flex items-center gap-2.5">
          <UserAvatar name={p.employeeName} className="h-7 w-7" />
          <span className="inline-flex items-center gap-2 font-medium">
            {p.employeeName}
            {p.hasArrears && <ArrearsBadge />}
          </span>
        </div>
      ),
    },
    { key: "paidDays", header: "Paid days", render: (p) => <span className="tabular-nums">{p.paidDays}/{p.workingDays}{p.lopDays > 0 && <span className="ml-1 text-danger dark:text-danger">(-{p.lopDays})</span>}</span> },
    { key: "gross", header: "Gross", render: (p) => inr(p.gross) },
    { key: "deductions", header: "Deductions", render: (p) => inr(p.totalDeductions) },
    { key: "net", header: "Net", render: (p) => <span className="font-semibold tabular-nums">{inr(p.net)}</span> },
    {
      key: "payment",
      header: "Payment",
      render: (p) => (
        <div className="space-y-0.5">
          <StatusBadge value={p.paymentStatus ?? undefined} />
          {p.paymentDate && <p className="text-xs text-muted-foreground">{fmtDate(p.paymentDate)}</p>}
          {p.paymentStatus === "FAILED" && p.paymentFailureReason && (
            <p className="max-w-[16rem] truncate text-xs text-danger" title={p.paymentFailureReason}>
              {p.paymentFailureReason}
            </p>
          )}
        </div>
      ),
    },
    {
      key: "view",
      header: "",
      className: "w-20 text-right",
      render: (p) => (
        <Button variant="outline" size="sm" className="h-7" onClick={() => onView(p)}>
          View
        </Button>
      ),
    },
  ];
}

export function RunDetail({
  runId,
  onBack,
  canProcess,
  canApprove,
  onCancelDraft,
  cancelling,
  onConfirmCancel,
}: {
  runId: string;
  onBack: () => void;
  canProcess: boolean;
  canApprove: boolean;
  onCancelDraft: (run: PayrollRunDTO | null) => void;
  cancelling: PayrollRunDTO | null;
  onConfirmCancel: () => Promise<void>;
}) {
  const qc = useQueryClient();
  const [payslipPage, setPayslipPage] = useState(1);
  const [payslip, setPayslip] = useState<PayslipDTO | null>(null);
  const [recalculateOpen, setRecalculateOpen] = useState(false);
  const [recordPaymentOpen, setRecordPaymentOpen] = useState(false);
  const [recalculateLop, setRecalculateLop] = useState<LopEntry[]>([]);
  const [confirmAction, setConfirmAction] = useState<{
    path: string;
    label: string;
    title: string;
    description: string;
    confirmLabel: string;
    body?: unknown;
  } | null>(null);

  const { data, isLoading, isError, error: runError, refetch: refetchRun } = useQuery({
    queryKey: ["payroll", "run", runId, payslipPage],
    queryFn: () =>
      api.get<{ run: PayrollRunDTO; payslips: PayslipDTO[]; totalPayslips: number; page: number; pageSize: number }>(
        `/api/v1/tenant/payroll/runs/${runId}?page=${payslipPage}&pageSize=100`
      ),
  });

  const run = data?.run;

  // Maker-checker (slice F10/R1): backend stamps processedBy with the
  // submitter's email (`PayrollMapper.requireNotSelfApproval`) and refuses
  // self-approval with 403 PAYROLL_SELF_APPROVAL — except an explicit OWNER
  // role, which the controller threads through. Mirror that here: compare
  // case-insensitively against the signed-in user's email, exempt OWNERs.
  // The approve button stays enabled (confirm-with-warning) so a refused
  // attempt still surfaces the backend message via toast.
  const session = useTenantSession();
  const currentUserEmail = session?.user.email ?? null;
  const isOwner = (session?.user.role ?? "").trim().toUpperCase() === "OWNER";
  const isPreparer =
    !!run &&
    !isOwner &&
    !!currentUserEmail &&
    (run.processedBy ?? "").trim().toLowerCase() === currentUserEmail.trim().toLowerCase();

  // Pay-group name for the summary badge (run DTO carries payGroupId only).
  const { data: payGroups, isError: payGroupsError } = useQuery({
    queryKey: PAY_GROUPS_QUERY_KEY,
    queryFn: loadPayGroups,
    retry: false,
  });
  const payGroupName = run?.payGroupId
    ? (payGroups ?? []).find((g) => g.id === run.payGroupId)?.name ?? (payGroupsError ? "Pay group unavailable" : null)
    : null;
  // Memoized rows: survives payslip-modal / confirmAction state changes
  // (was an inline empty-array fallback — fresh identity only while loading,
  // but the memoized fallback keeps the empty case stable too).
  const payslips = useMemo(() => data?.payslips ?? EMPTY_PAYSLIP_ROWS, [data]);

  // Validation issues carry employeeId only — resolve display names from
  // the payslips already loaded for this run.
  const employeeNameById = useMemo(
    () => new Map(payslips.map((p) => [p.employeeId, `${p.employeeName} (${p.employeeCode})`])),
    [payslips],
  );

  const action = useMutation({
    mutationFn: ({ path, label, body }: { path: string; label: string; body?: unknown }) =>
      api.post(path, body).then(() => label),
    onSuccess: (label) => {
      toast.success(label);
      qc.invalidateQueries({ queryKey: ["payroll"] });
    },
    onError: (err: Error) => {
      // Maker-checker refusal: prefer the specific copy, fall back to the
      // backend message for any other failure.
      const code = err instanceof ApiClientError ? err.code : (err as { code?: string }).code;
      if (code === "PAYROLL_SELF_APPROVAL") {
        toast.error(`You prepared this run — another approver must approve it. (${err.message})`);
      } else {
        toast.error(err.message);
      }
    },
  });

  const stepIndex = run ? STEPS.findIndex((s) => s.key === run.status) : -1;


  // Deps audit: buildPayslipColumns captures only onView (= setPayslip,
  // guaranteed stable by React) plus module imports — nothing else from this
  // component — so [setPayslip] never recomputes after mount, and opening the
  // payslip modal / setting confirmAction cannot recreate the columns.
  const payslipColumns = useMemo(() => buildPayslipColumns(setPayslip), [setPayslip]);

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <button onClick={onBack} className="inline-flex items-center gap-1 rounded-md text-sm font-medium text-muted-foreground hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-1">
          <ChevronLeft className="h-4 w-4" /> All runs
        </button>
        {run && (
          <div className="flex flex-wrap gap-2">
            {run.status === "DRAFT" && canProcess && (
              <Button
                variant="outline"
                size="sm"
                disabled={action.isPending}
                onClick={() => setRecalculateOpen(true)}
              >
                <RefreshCw className="mr-1.5 h-3.5 w-3.5" /> Recalculate
              </Button>
            )}
            {run.status === "DRAFT" && canProcess && (
              <ContractorGenerateButton runId={run.id} />
            )}
            {run.status === "DRAFT" && canProcess && (
              <MutButton
                size="sm"
                loading={action.isPending && action.variables?.path.endsWith("/submit")}
                onClick={() => action.mutate({ path: `/api/v1/tenant/payroll/runs/${run.id}/submit`, label: "Run submitted for approval." })}
              >
                <Send className="mr-1.5 h-3.5 w-3.5" /> Submit
              </MutButton>
            )}
            {run.status === "PENDING_APPROVAL" && canApprove && (
              <MutButton
                size="sm"
                loading={action.isPending && action.variables?.path.endsWith("/approve")}
                onClick={() =>
                  setConfirmAction({
                    path: `/api/v1/tenant/payroll/runs/${run.id}/approve`,
                    label: "Run approved.",
                    title: `Approve the ${periodLabel(run.periodMonth, run.periodYear)} payroll run?`,
                    description: `${isPreparer ? "You prepared this run — another approver must approve. " : ""}${periodLabel(run.periodMonth, run.periodYear)} payroll for ${run.employeeCount} employees · Net total ${inr(run.totalNet)}.`,
                    confirmLabel: "Approve run",
                  })
                }
              >
                <CheckCircle2 className="mr-1.5 h-3.5 w-3.5" /> Approve
              </MutButton>
            )}
            {run.status === "APPROVED" && canProcess && (
              <Button variant="outline" size="sm" onClick={() => setRecordPaymentOpen(true)}>
                <Banknote className="mr-1.5 h-3.5 w-3.5" /> Record bank payment
              </Button>
            )}
            {run.status === "APPROVED" && canApprove && (
              <MutButton
                size="sm"
                loading={action.isPending && action.variables?.path.endsWith("/mark-paid")}
                onClick={() =>
                  setConfirmAction({
                    path: `/api/v1/tenant/payroll/runs/${run.id}/mark-paid`,
                    label: "Run marked as paid — employees notified.",
                    title: `Mark the ${periodLabel(run.periodMonth, run.periodYear)} payroll run as paid?`,
                    description: `${periodLabel(run.periodMonth, run.periodYear)} payroll for ${run.employeeCount} employees · Net total ${inr(run.totalNet)}. Employees will be notified when this run is marked as paid.`,
                    confirmLabel: "Mark paid",
                  })
                }
              >
                <Banknote className="mr-1.5 h-3.5 w-3.5" /> Mark paid
              </MutButton>
            )}
            {run.status === "PAID" && canApprove && (
              <MutButton
                size="sm"
                loading={action.isPending && action.variables?.path.endsWith("/lock")}
                onClick={() =>
                  setConfirmAction({
                    path: `/api/v1/tenant/payroll/runs/${run.id}/lock`,
                    label: "Run locked — it can no longer be reversed or recalculated.",
                    title: `Lock the ${periodLabel(run.periodMonth, run.periodYear)} payroll run?`,
                    description: "A locked run is final: it cannot be recalculated, cancelled or reversed. Loan recoveries and payslips stay as paid.",
                    confirmLabel: "Lock run",
                  })
                }
              >
                <Lock className="mr-1.5 h-3.5 w-3.5" /> Lock run
              </MutButton>
            )}
            {run.status === "PAID" && canApprove && (
              <Button
                variant="outline"
                size="sm"
                className="text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
                disabled={action.isPending}
                onClick={() =>
                  setConfirmAction({
                    path: `/api/v1/tenant/payroll/runs/${run.id}/reverse`,
                    label: "Run reversed — loan recoveries rolled back; payslips kept as history.",
                    title: `Reverse the ${periodLabel(run.periodMonth, run.periodYear)} payroll run?`,
                    description: "The run is marked REVERSED, its loan recoveries are rolled back to PENDING, and it drops out of later YTD projections. Payslips remain as immutable payment history. A LOCKED run cannot be reversed.",
                    confirmLabel: "Reverse run",
                    body: { reason: "Reversed from payroll run detail" },
                  })
                }
              >
                <RotateCcw className="mr-1.5 h-3.5 w-3.5" /> Reverse run
              </Button>
            )}
            {run.status === "DRAFT" && canProcess && (
              <Button variant="outline" size="sm" className="text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle" onClick={() => onCancelDraft(run)}>
                <Trash2 className="mr-1.5 h-3.5 w-3.5" /> Cancel draft
              </Button>
            )}
            <Button variant="outline" size="sm" onClick={() => exportCsv(run)}>
              <Download className="mr-1.5 h-3.5 w-3.5" /> Export CSV
            </Button>
            <Button variant="outline" size="sm" onClick={() => exportEcr(run)}>
              <Download className="mr-1.5 h-3.5 w-3.5" /> PF ECR
            </Button>
            <Button variant="outline" size="sm" onClick={() => exportEsi(run)}>
              <Download className="mr-1.5 h-3.5 w-3.5" /> ESI MC
            </Button>
            <Button variant="outline" size="sm" onClick={() => exportPt(run)}>
              <Download className="mr-1.5 h-3.5 w-3.5" /> PT
            </Button>
            {(run.status === "APPROVED" || run.status === "PAID") && (
              <Button variant="outline" size="sm" onClick={() => exportBankAdvice(run)}>
                <Download className="mr-1.5 h-3.5 w-3.5" /> Bank advice (NEFT)
              </Button>
            )}
          </div>
        )}
      </div>

      {run && run.status === "PENDING_APPROVAL" && canApprove && isPreparer && (
        <div className="flex items-start gap-3 rounded-lg border border-warning/30 bg-warning-subtle p-4 text-sm text-warning shadow-xs dark:border-warning/30 dark:bg-warning-subtle dark:text-warning">
          <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
          <p>You prepared this run — another approver must approve.</p>
        </div>
      )}

      {isError && !run ? (
        <InlineErrorMessage message={(runError as Error).message} error={runError} onRetry={() => void refetchRun()} />
      ) : isLoading || !run ? (
        <div className="space-y-4">
          <div className="h-20 animate-pulse rounded-lg border bg-muted/30" />
          <div className="h-64 animate-pulse rounded-lg border bg-muted/30" />
        </div>
      ) : (
        <>
          <PayrollRunSummary run={run} stepIndex={stepIndex} payGroupName={payGroupName} />

          <RunValidationPanel runId={run.id} employeeNameById={employeeNameById} />

          <DataTable
            columns={payslipColumns}
            rows={payslips}
            rowKey={payslipRowKey}
            loading={isLoading}
            error={isError}
            onRetry={() => void refetchRun()}
            compact
            page={payslipPage}
            total={data?.totalPayslips}
            pageSize={100}
            onPageChange={setPayslipPage}
            emptyTitle="No payslips in this run"
            emptyDescription="Only employees with an effective salary structure receive payslips."
          />

          <PayrollJournalPanel
            runId={run.id}
            runStatus={run.status}
            canProcess={canProcess}
            employeeNameById={employeeNameById}
          />
        </>
      )}

      <Dialog open={recalculateOpen} onOpenChange={setRecalculateOpen}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle>Recalculate draft run</DialogTitle>
            <DialogDescription>Recomputes payslips from current salary structures and rules. Optionally override per-employee LOP days below.</DialogDescription>
          </DialogHeader>
          <LopInputs entries={recalculateLop} onChange={setRecalculateLop} />
          <DialogFooter>
            <Button variant="outline" onClick={() => setRecalculateOpen(false)}>Cancel</Button>
            <MutButton
              loading={action.isPending && action.variables?.path.endsWith('/recalculate')}
              onClick={async () => {
                await action.mutateAsync({
                  path: `/api/v1/tenant/payroll/runs/${runId}/recalculate`,
                  label: "Draft run recalculated from current data.",
                  body: { employeeLopDays: toLopMap(recalculateLop) },
                });
                // Refresh the validation panel against the recalculated run
                // (the action's ["payroll"] invalidation already covers it;
                // kept explicit so the intent survives refactors).
                qc.invalidateQueries({ queryKey: ["payroll", "run", runId, "validation-report"] });
                setRecalculateLop([]);
                setRecalculateOpen(false);
              }}
            >
              Recalculate
            </MutButton>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      {run && (
        <RecordPaymentDialog
          run={run}
          payslips={payslips}
          open={recordPaymentOpen}
          onOpenChange={setRecordPaymentOpen}
        />
      )}

      <PayslipModal payslip={payslip} open={!!payslip} onOpenChange={(open) => !open && setPayslip(null)} />

      <ConfirmDialog
        open={!!cancelling}
        onOpenChange={(open) => !open && onCancelDraft(null)}
        title={`Cancel the draft run for ${periodLabel(cancelling?.periodMonth, cancelling?.periodYear)}?`}
        description="All payslips in this draft are deleted. This cannot be undone."
        confirmLabel="Cancel run"
        destructive
        onConfirm={onConfirmCancel}
      />

      <ConfirmDialog
        open={!!confirmAction}
        onOpenChange={(open) => !open && setConfirmAction(null)}
        title={confirmAction?.title ?? ""}
        description={confirmAction?.description}
        confirmLabel={confirmAction?.confirmLabel ?? "Confirm"}
        onConfirm={async () => {
          if (!confirmAction) return;
          await action.mutateAsync({ path: confirmAction.path, label: confirmAction.label, body: confirmAction.body });
        }}
      />
    </div>
  );
}
