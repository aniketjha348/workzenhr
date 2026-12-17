"use client";

// WorkZen HR — Onboarding & Exit: Exits tab. Split from lifecycle-bits.tsx
// (Wave 10, plan §6); the page shell, Onboarding and Probation tabs live in
// LifecyclePage.tsx, OnboardingTab.tsx and ProbationTab.tsx, the Templates
// tab in TemplatesTab.tsx, and this tab's dialogs/cards in their own files.

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { LogOut, Plus } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { ExitRecordDTO } from "@/modules/lifecycle/types";
import { fmtDate, inr } from "@/shared/utils/format";
import { ExportButton, type ExportColumn } from "@/components/export/export-button";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Button } from "@/components/ui/button";
import { ExitCard } from "./ExitCard";
import { ExitFlowsSection } from "./ExitFlowsSection";
import { EMPTY_EXIT_ROWS, EXITS_URL, exitRowKey, exitTypeLabel } from "./exit-constants";
import type { ExitForm } from "./exit-types";
import { InitiateExitDialog } from "./InitiateExitDialog";
import { SettlementPreviewDialog } from "./SettlementPreviewDialog";

// ---------- Exits tab ----------

// Tier A: captures nothing from any component — renders reference only
// module imports (UserAvatar, exitTypeLabel, fmtDate, StatusBadge, inr).
const HISTORY_COLUMNS: Column<ExitRecordDTO>[] = [
  {
    key: "employee",
    header: "Employee",
    render: (r) => (
      <div className="flex items-center gap-2.5">
        <UserAvatar name={r.employeeName} className="h-7 w-7" />
        <div className="min-w-0">
          <p className="truncate font-medium">{r.employeeName}</p>
          <p className="text-xs text-muted-foreground">{r.employeeCode}</p>
        </div>
      </div>
    ),
  },
  { key: "type", header: "Type", render: (r) => exitTypeLabel(r.type) },
  {
    key: "notice",
    header: "Notice date",
    render: (r) => <span className="text-muted-foreground">{fmtDate(r.noticeDate)}</span>,
  },
  { key: "lwd", header: "Last working day", render: (r) => fmtDate(r.lastWorkingDate) },
  { key: "status", header: "Status", render: (r) => <StatusBadge value={r.status} /> },
  {
    key: "settledAt",
    header: "Settled",
    render: (r) => (r.settledAt ? fmtDate(r.settledAt) : <span className="text-muted-foreground">—</span>),
  },
  {
    key: "net",
    header: "Net payable",
    className: "text-right",
    render: (r) =>
      r.settlement ? (
        <span className="tabular-nums font-medium">{inr(r.settlement.netPayable)}</span>
      ) : (
        <span className="text-muted-foreground">—</span>
      ),
  },
];

const HISTORY_EXPORT_COLUMNS: ExportColumn<ExitRecordDTO>[] = [
  { key: "employeeName", label: "Employee" },
  { key: "employeeCode", label: "Code" },
  { key: "type", label: "Type", format: (_v, r) => exitTypeLabel(r.type) },
  { key: "noticeDate", label: "Notice date" },
  { key: "lastWorkingDate", label: "Last working day" },
  { key: "status", label: "Status" },
  { key: "settledAt", label: "Settled" },
];

export function ExitsTab() {
  const qc = useQueryClient();
  const [initiateOpen, setInitiateOpen] = useState(false);
  const [previewing, setPreviewing] = useState<ExitRecordDTO | null>(null);
  const [settling, setSettling] = useState<ExitRecordDTO | null>(null);
  const [cancelling, setCancelling] = useState<ExitRecordDTO | null>(null);

  const { data, isLoading, isError, error, refetch } = useQuery({
    queryKey: ["lifecycle", "exits"],
    queryFn: () => api.get<{ rows: ExitRecordDTO[] }>(EXITS_URL),
  });
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const initiate = useMutation({
    mutationFn: (form: ExitForm) =>
      api.post(EXITS_URL, {
        employeeId: form.employeeId,
        type: form.type,
        reason: form.reason.trim(),
        noticeDate: form.noticeDate,
        lastWorkingDate: form.lastWorkingDate,
        notes: form.notes.trim() || null,
      }),
    onSuccess: () => {
      toast.success("Exit initiated — offboarding checklist generated from active EXIT templates.");
      setInitiateOpen(false);
      void qc.invalidateQueries({ queryKey: ["lifecycle"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const settle = useMutation({
    mutationFn: (id: string) => api.post(`${EXITS_URL}/${id}/settle`, {}),
    onSuccess: () => {
      toast.success("Full & final settled — employee marked as exited and their sessions revoked.");
      setSettling(null);
      void qc.invalidateQueries({ queryKey: ["lifecycle"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const cancel = useMutation({
    mutationFn: (id: string) => api.patch(`${EXITS_URL}/${id}`, { status: "CANCELLED" }),
    onSuccess: () => {
      toast.success("Exit cancelled — employment status restored.");
      setCancelling(null);
      void qc.invalidateQueries({ queryKey: ["lifecycle"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const rows = data?.rows ?? EMPTY_EXIT_ROWS;
  const { active, history } = useMemo(
    () => ({
      active: rows.filter((r) => r.status === "INITIATED" || r.status === "IN_PROGRESS"),
      history: rows.filter((r) => r.status !== "INITIATED" && r.status !== "IN_PROGRESS"),
    }),
    [rows],
  );

  return (
    <div className="space-y-6">
      <div className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 className="text-sm font-semibold">In progress ({active.length})</h2>
          <Button size="sm" onClick={() => setInitiateOpen(true)}>
            <Plus className="mr-1.5 h-4 w-4" /> Initiate exit
          </Button>
        </div>
        {isError ? (
          <InlineErrorMessage message={error.message} error={error} onRetry={handleRetry} />
        ) : isLoading ? (
          <div className="space-y-3">
            {Array.from({ length: 2 }).map((_, i) => (
              <div key={i} className="h-36 animate-pulse rounded-lg border bg-muted/30" />
            ))}
          </div>
        ) : active.length === 0 ? (
          <EmptyState
            icon={LogOut}
            title="No exits in progress"
            description="Initiate an exit to move an employee to their notice period and generate the offboarding checklist."
            action={
              <Button onClick={() => setInitiateOpen(true)}>
                <Plus className="mr-1.5 h-4 w-4" /> Initiate exit
              </Button>
            }
          />
        ) : (
          <div className="space-y-3">
            {active.map((r) => (
              <ExitCard
                key={r.id}
                exit={r}
                onPreview={() => setPreviewing(r)}
                onSettle={() => setSettling(r)}
                onCancel={() => setCancelling(r)}
              />
            ))}
          </div>
        )}
      </div>

      {!isError && (
        <div className="space-y-3">
          <h2 className="text-sm font-semibold">History</h2>
          <DataTable
            columns={HISTORY_COLUMNS}
            rows={history}
            loading={isLoading}
            rowKey={exitRowKey}
            compact
            emptyTitle="No completed exits yet"
            emptyDescription="Settled and cancelled exits appear here."
            exportSlot={
              <ExportButton
                rows={history}
                columns={HISTORY_EXPORT_COLUMNS}
                filename="exit-history.csv"
                formats={["csv", "excel"]}
              />
            }
          />
        </div>
      )}

      <InitiateExitDialog
        open={initiateOpen}
        onOpenChange={setInitiateOpen}
        loading={initiate.isPending}
        onSubmit={(form) => initiate.mutate(form)}
      />

      <ExitFlowsSection />

      <SettlementPreviewDialog
        exit={previewing}
        open={Boolean(previewing)}
        onOpenChange={(o) => !o && setPreviewing(null)}
        onSettle={(r) => {
          setPreviewing(null);
          setSettling(r);
        }}
      />

      <ConfirmDialog
        open={Boolean(settling)}
        onOpenChange={(o) => !o && setSettling(null)}
        title={`Settle & close the exit for ${settling?.employeeName ?? ""}?`}
        description="The full & final settlement is recorded, the employee is marked as exited and their active sessions are revoked. This cannot be undone."
        confirmLabel="Settle & close"
        onConfirm={async () => {
          if (settling) await settle.mutateAsync(settling.id);
        }}
      />

      <ConfirmDialog
        open={Boolean(cancelling)}
        onOpenChange={(o) => !o && setCancelling(null)}
        title={`Cancel the exit for ${cancelling?.employeeName ?? ""}?`}
        description="The offboarding checklist is discarded and the employee status is restored to what it was before the exit was initiated."
        confirmLabel="Cancel exit"
        destructive
        onConfirm={async () => {
          if (cancelling) await cancel.mutateAsync(cancelling.id);
        }}
      />
    </div>
  );
}
