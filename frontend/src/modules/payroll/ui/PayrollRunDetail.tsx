"use client";

// Payroll runs - run detail view (the run cockpit, issue #106).
//
// Layout: summary/stepper, one state-driven primary action plus an overflow
// for everything secondary, pre-flight checks (auto-open before approval),
// variance vs the previous run, the payslip table and the GL journal panel.
// The state machine lives in payroll-run-state.ts; this file owns queries,
// mutations and dialogs.

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { ChevronLeft } from "lucide-react";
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
import { Checkbox } from "@/components/ui/checkbox";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { periodLabel } from "@/shared/utils/date-utils";
import { PayslipModal } from "./PayslipModal";
import { ArrearsBadge } from "./PayslipArrears";
import { LopInputs, toLopMap, type LopEntry } from "./PayrollLopInputs";
import { PayrollRunSummary, STEPS } from "./PayrollRunSummary";
import { exportBankAdvice, exportCsv, exportEcr, exportEsi, exportPt } from "./PayrollRunExports";
import { RunValidationPanel } from "./PayrollRunValidation";
import { RunVariancePanel } from "./PayrollRunVariance";
import { PayrollRunActions } from "./PayrollRunActions";
import { PayrollApproveDialog } from "./PayrollApproveDialog";
import { payrollRunGuidance } from "./payroll-run-state";
import { loadPayGroups, PAY_GROUPS_QUERY_KEY } from "./PayGroupsTab";
import { PayrollJournalPanel } from "./PayrollJournalPanel";
import { RecordPaymentDialog } from "./RecordPaymentDialog";

const EMPTY_PAYSLIP_ROWS: PayslipDTO[] = [];
const payslipRowKey = (p: PayslipDTO) => p.id;

// Deps audit: buildPayslipColumns captures only its `onView` argument,
// which callers pass as the guaranteed-stable setPayslip setter; every
// other render references only module imports (UserAvatar, inr, Button).
function buildPayslipColumns(onView: (p: PayslipDTO) => void): Column<PayslipDTO>[] {
  return [
    { key: "code", header: "Code", render: (p) => <span className="font-mono text-xs text-muted-foreground">{p.employeeCode}</span> },
    {
      key: "employee",
      header: "Employee",
      render: (p) => (
        <div className="flex items-center gap-2.5">
          <UserAvatar name={p.employeeName ?? p.employeeId} className="h-7 w-7" />
          <span className="inline-flex items-center gap-2 font-medium">
            {p.employeeName ?? p.employeeId}
            {p.hasArrears && <ArrearsBadge />}
          </span>
        </div>
      ),
    },
    { key: "paidDays", header: "Paid days", render: (p) => <span className="tabular-nums">{p.paidDays}/{p.workingDays}{p.lopDays > 0 && <span className="ml-1 font-medium text-danger">(-{p.lopDays})</span>}</span> },
    { key: "gross", header: "Gross", className: "text-right", render: (p) => <span className="tabular-nums">{inr(p.gross)}</span> },
    { key: "deductions", header: "Deductions", className: "text-right", render: (p) => <span className="tabular-nums text-muted-foreground">{inr(p.totalDeductions)}</span> },
    { key: "net", header: "Net", className: "text-right", render: (p) => <span className={`font-semibold tabular-nums ${p.net < 0 ? "text-danger" : "text-foreground"}`}>{inr(p.net)}</span> },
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
          {p.paymentStatus === "HELD" && p.paymentHoldReason && (
            <p className="max-w-[16rem] truncate text-xs text-warning" title={p.paymentHoldReason}>
              {p.paymentHoldReason}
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
  const [allowNegativeNet, setAllowNegativeNet] = useState(false);
  const [recordPaymentOpen, setRecordPaymentOpen] = useState(false);
  const [approveOpen, setApproveOpen] = useState(false);
  const [reverseOpen, setReverseOpen] = useState(false);
  const [reverseReason, setReverseReason] = useState("");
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
  // role, which the controller threads through. Mirror that here so the
  // cockpit disables Approve for the preparer instead of letting them click
  // into a refusal; the backend guard stays the authority.
  const session = useTenantSession();
  const currentUserEmail = session?.user.email ?? null;
  const isOwner = (session?.user.role ?? "").trim().toUpperCase() === "OWNER";
  const isPreparer =
    !!run &&
    !isOwner &&
    !!currentUserEmail &&
    (run.processedBy ?? "").trim().toLowerCase() === currentUserEmail.trim().toLowerCase();

  const guidance = run
    ? payrollRunGuidance(run, { canProcess, canApprove, isPreparer, isOwner })
    : { primary: null, hint: null };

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
    () => new Map(payslips.map((p) => [p.employeeId, `${p.employeeName ?? p.employeeId} (${p.employeeCode ?? "—"})`])),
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

  const openRecalculate = (opts?: { allowNegativeNet?: boolean }) => {
    if (opts?.allowNegativeNet) setAllowNegativeNet(true);
    setRecalculateOpen(true);
  };

  const reviewPayslip = (payslipId: string) => {
    const target = payslips.find((p) => p.id === payslipId);
    if (target) setPayslip(target);
    else toast.error("That payslip is on another page of this run. Navigate to its page in the table below to open it.");
  };

  const confirmMarkPaid = () => {
    if (!run) return;
    setConfirmAction({
      path: `/api/v1/tenant/payroll/runs/${run.id}/mark-paid`,
      label: "Run marked as paid — employees notified.",
      title: `Mark the ${periodLabel(run.periodMonth, run.periodYear)} payroll run as paid?`,
      description: `${periodLabel(run.periodMonth, run.periodYear)} payroll for ${run.employeeCount} employees · Net total ${inr(run.totalNet)}. Employees will be notified when this run is marked as paid. Held employees stay unpaid but count as settled.`,
      confirmLabel: "Mark paid",
    });
  };

  const confirmLock = () => {
    if (!run) return;
    setConfirmAction({
      path: `/api/v1/tenant/payroll/runs/${run.id}/lock`,
      label: "Run locked — it can no longer be reversed or recalculated.",
      title: `Lock the ${periodLabel(run.periodMonth, run.periodYear)} payroll run?`,
      description: "A locked run is final: it cannot be recalculated, cancelled or reversed. Loan recoveries and payslips stay as paid.",
      confirmLabel: "Lock run",
    });
  };

  const confirmReverse = () => {
    if (!run) return;
    setReverseReason("");
    setReverseOpen(true);
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <button type="button" onClick={onBack} className="-ml-2 inline-flex items-center gap-1 rounded-md px-2 py-1 text-sm font-medium text-muted-foreground transition-colors duration-(--motion-duration-fast) hover:bg-accent/60 hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring/50 focus-visible:ring-offset-1 max-sm:min-h-11">
          <ChevronLeft className="h-4 w-4" /> All runs
        </button>
        {run && (
          <PayrollRunActions
            run={run}
            guidance={guidance}
            busy={action.isPending}
            canProcess={canProcess}
            canApprove={canApprove}
            onSubmit={() =>
              action.mutate({ path: `/api/v1/tenant/payroll/runs/${run.id}/submit`, label: "Run submitted for approval." })
            }
            onApprove={() => setApproveOpen(true)}
            onRecordPayment={() => setRecordPaymentOpen(true)}
            onMarkPaid={confirmMarkPaid}
            onLock={confirmLock}
            onRecalculate={() => openRecalculate()}
            onCancelDraft={() => onCancelDraft(run)}
            onReverse={confirmReverse}
            onExportCsv={() => exportCsv(run)}
            onExportEcr={() => exportEcr(run)}
            onExportEsi={() => exportEsi(run)}
            onExportPt={() => exportPt(run)}
            onExportBankAdvice={() => exportBankAdvice(run)}
          />
        )}
      </div>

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

          <div className="grid gap-4 xl:grid-cols-2">
            <RunValidationPanel
              runId={run.id}
              runStatus={run.status}
              autoOpen={run.status === "DRAFT" || run.status === "PENDING_APPROVAL"}
              employeeNameById={employeeNameById}
              onReviewPayslip={reviewPayslip}
              onRecalculateConsent={() => openRecalculate({ allowNegativeNet: true })}
              onEditLop={() => openRecalculate()}
            />
            <RunVariancePanel runId={run.id} employeeNameById={employeeNameById} />
          </div>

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

      <Dialog
        open={recalculateOpen}
        onOpenChange={(next) => {
          setRecalculateOpen(next);
          if (!next) setAllowNegativeNet(false);
        }}
      >
        <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-lg">
          <DialogHeader>
            <DialogTitle>Recalculate draft run</DialogTitle>
            <DialogDescription>Recomputes payslips from current salary structures and rules. Optionally override per-employee LOP days below.</DialogDescription>
          </DialogHeader>
          <LopInputs entries={recalculateLop} onChange={setRecalculateLop} />
          <div className={`flex items-start gap-2.5 rounded-lg border p-3 transition-colors duration-(--motion-duration-fast) ${allowNegativeNet ? "border-warning/40 bg-warning-subtle/50" : "border-border/80 bg-surface-sunken/30"}`}>
            <Checkbox
              id="allow-negative-net"
              checked={allowNegativeNet}
              onCheckedChange={(value) => setAllowNegativeNet(value === true)}
            />
            <div className="space-y-0.5">
              <Label htmlFor="allow-negative-net" className="text-sm font-medium">
                Allow negative net pay
              </Label>
              <p className="text-xs text-muted-foreground">
                Off by default: recalculation refuses when an employee&apos;s net would be
                negative. Turn this on only after reviewing those employees — they will owe
                the company, and the bank advice will not pay them.
              </p>
            </div>
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setRecalculateOpen(false)}>Cancel</Button>
            <MutButton
              loading={action.isPending && action.variables?.path.endsWith('/recalculate')}
              onClick={async () => {
                await action.mutateAsync({
                  path: `/api/v1/tenant/payroll/runs/${runId}/recalculate`,
                  label: "Draft run recalculated from current data.",
                  body: {
                    employeeLopDays: toLopMap(recalculateLop),
                    ...(allowNegativeNet ? { allowNegativeNet: true } : {}),
                  },
                });
                // Refresh the checks panel against the recalculated run
                // (the action's ["payroll"] invalidation already covers it;
                // kept explicit so the intent survives refactors).
                qc.invalidateQueries({ queryKey: ["payroll", "run", runId, "validation-report"] });
                setRecalculateLop([]);
                setAllowNegativeNet(false);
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

      {run && (
        <PayrollApproveDialog
          run={run}
          open={approveOpen}
          onOpenChange={setApproveOpen}
          employeeNameById={employeeNameById}
          busy={action.isPending}
          onConfirm={async (negativeNetConsentEmployeeIds) => {
            await action.mutateAsync({
              path: `/api/v1/tenant/payroll/runs/${run.id}/approve`,
              label: "Run approved.",
              body: { negativeNetConsentEmployeeIds },
            });
          }}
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

      <Dialog
        open={reverseOpen}
        onOpenChange={(next) => {
          setReverseOpen(next);
          if (!next) setReverseReason("");
        }}
      >
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle>
              Reverse the {periodLabel(run?.periodMonth, run?.periodYear)} payroll run?
            </DialogTitle>
            <DialogDescription>
              The run is marked REVERSED, its loan recoveries are rolled back to PENDING, and it drops out of later YTD projections. Payslips remain as immutable payment history. A LOCKED run cannot be reversed.
            </DialogDescription>
          </DialogHeader>
          <div className="space-y-1.5">
            <Label htmlFor="reverse-run-reason">Reason for reversal</Label>
            <Textarea
              id="reverse-run-reason"
              rows={3}
              maxLength={500}
              value={reverseReason}
              onChange={(e) => setReverseReason(e.target.value)}
              placeholder="Explain why this paid run is being reversed…"
            />
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setReverseOpen(false)}>Cancel</Button>
            <MutButton
              variant="destructive"
              disabled={!run || !reverseReason.trim()}
              loading={action.isPending && action.variables?.path.endsWith("/reverse")}
              onClick={async () => {
                if (!run || !reverseReason.trim()) return;
                await action.mutateAsync({
                  path: `/api/v1/tenant/payroll/runs/${run.id}/reverse`,
                  label: "Run reversed — loan recoveries rolled back; payslips kept as history.",
                  body: { reason: reverseReason.trim() },
                });
                setReverseReason("");
                setReverseOpen(false);
              }}
            >
              Reverse run
            </MutButton>
          </DialogFooter>
        </DialogContent>
      </Dialog>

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
