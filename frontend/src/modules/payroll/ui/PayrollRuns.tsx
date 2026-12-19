"use client";

// Payroll — "Runs" tab (payroll:read_all). List of runs with a New run
// dialog; clicking a run opens the detail view: status stepper, totals,
// payslips table and status-gated actions (submit / approve / mark paid /
// cancel draft / CSV export).

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus } from "lucide-react";
import { navigate, useRoute } from "@/components/layout/router.client";
import { buildQueryString, useUrlInt } from "@/shared/utils/use-url-state.client";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { ListResponse } from "@/shared/types/common.types";
import { PAYROLL_RUN_TYPE_LABELS, type ManualSettlementLineDTO, type PayrollRunDTO, type PayrollRunType } from "@/modules/payroll/types";
import { fmtDate, inr } from "@/shared/utils/format";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { periodLabel } from "@/shared/utils/date-utils";
import { NewRunDialog } from "./PayrollRunNewDialog";
import { RunDetail } from "./PayrollRunDetail";
import { loadPayGroups, PAY_GROUPS_QUERY_KEY } from "./PayGroupsTab";

// Stable-props contract (Phase 1 memo Batch 2): module-stable columns /
// rowKeys / empty arrays so the memoized DataTable can skip re-renders when
// only unrelated state (new-run dialog, payslip modal, confirm dialogs)
// changes. Deps audit (F10): buildRunColumns captures only its
// payGroupNameById argument (rebuilt when the shared pay-groups query data
// changes); every other render references only module imports
// (periodLabel, StatusBadge, inr, fmtDate). RunsTab memoizes the column
// array on [hasRunType, hasPayGroup, payGroupNameById].

const EMPTY_RUN_ROWS: PayrollRunDTO[] = [];
const PAYROLL_RUNS_PAGE_SIZE = 50;
const runRowKey = (r: PayrollRunDTO) => r.id;

function buildRunColumns(payGroupNameById: ReadonlyMap<string, string>, payGroupsUnavailable = false): Column<PayrollRunDTO>[] {
  return [
  { key: "period", header: "Period", mobile: "primary", render: (r) => <span className="font-medium">{periodLabel(r.periodMonth, r.periodYear)}</span> },
  { key: "status", header: "Status", mobile: "primary", render: (r) => <StatusBadge value={r.status} /> },
  // Slice F10/R1: group + type columns are filtered in by RunsTab only when
  // at least one row carries the DTO fields, so pre-R1 payloads render
  // exactly as before (graceful fallback, no empty columns). The run DTO
  // carries payGroupId only — the name is resolved from the pay-groups list.
  { key: "runTypeBadge", header: "Type", mobile: "primary", render: (r) => r.runType ? <Badge variant="outline">{PAYROLL_RUN_TYPE_LABELS[r.runType] ?? r.runType}</Badge> : <span className="text-muted-foreground">—</span> },
  {
    key: "payGroupBadge",
    header: "Pay group",
    render: (r) =>
      r.payGroupId ? (
        <Badge variant="secondary">{payGroupNameById.get(r.payGroupId) ?? (payGroupsUnavailable ? "Pay group unavailable" : "Grouped run")}</Badge>
      ) : (
        <span className="text-muted-foreground">All employees</span>
      ),
  },
  { key: "employees", header: "Employees", mobile: "Employees", render: (r) => <span className="tabular-nums">{r.employeeCount}</span> },
  { key: "gross", header: "Gross", mobile: "Gross", className: "tabular-nums", render: (r) => inr(r.totalGross, { compact: true }) },
  { key: "deductions", header: "Deductions", mobile: "Deductions", className: "tabular-nums", render: (r) => inr(r.totalDeductions, { compact: true }) },
  { key: "net", header: "Net", mobile: "primary", render: (r) => <span className="font-semibold tabular-nums">{inr(r.totalNet)}</span> },
  { key: "processedBy", header: "Processed by", mobile: "Processed by", render: (r) => <span className="text-muted-foreground">{r.processedBy ?? "—"}</span> },
  { key: "approvedBy", header: "Approved by", mobile: "Approved by", render: (r) => <span className="text-muted-foreground">{r.approvedBy ?? "—"}</span> },
  { key: "paidAt", header: "Paid at", mobile: "Paid at", render: (r) => (r.paidAt ? fmtDate(r.paidAt) : "—") },
  ];
}

export function RunsTab() {
  const permissions = usePermissions();
  const canProcess = hasPerm(permissions, "payroll:process");
  const canApprove = hasPerm(permissions, "payroll:approve");
  const qc = useQueryClient();

  const [selectedId, setSelectedId] = useState<string | null>(null);
  const route = useRoute();
  const [newOpen, setNewOpen] = useState(false);
  const [cancelling, setCancelling] = useState<PayrollRunDTO | null>(null);
  const actionParam = route.query.action;
  const effectiveNewOpen = newOpen || (canProcess && actionParam === "new");
  const handleNewOpenChange = useCallback(
    (next: boolean) => {
      setNewOpen(next);
      if (!next && actionParam === "new") {
        navigate(`${route.path}${buildQueryString(route.query, { action: undefined })}`, { replace: true });
      }
    },
    [actionParam, route.path, route.query],
  );

  // PAY-UI-02: server-side pagination; the page lives in the URL so returning
  // from a run detail keeps the selected page.
  const [page, setPage] = useUrlInt("page", 1);
  const safePage = page < 1 ? 1 : page;
  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ["payroll", "runs", safePage],
    queryFn: () =>
      api.get<ListResponse<PayrollRunDTO>>(
        `/api/v1/tenant/payroll/runs?page=${safePage}&pageSize=${PAYROLL_RUNS_PAGE_SIZE}`
      ),
  });

  const invalidate = () => {
    qc.invalidateQueries({ queryKey: ["payroll"] });
  };

  const create = useMutation({
    mutationFn: ({ month, year, employeeLopDays, payGroupId, runType, manualSettlementLines }: { month: number; year: number; employeeLopDays?: Record<string, number>; payGroupId?: string; runType?: PayrollRunType; manualSettlementLines?: ManualSettlementLineDTO[] }) =>
      // Backend returns the run directly (ApiResponse unwrapped by the client).
      api.post<PayrollRunDTO>("/api/v1/tenant/payroll/runs", {
        month,
        year,
        employeeLopDays,
        // Slice R1: optional scoping/kind (PayrollRunCreateRequest). payGroupId
        // omitted for "All employees" (null = whole tenant); runType always sent.
        ...(payGroupId ? { payGroupId } : {}),
        ...(runType ? { runType } : {}),
        // Slice F19: manual settlement lines only for FINAL_SETTLEMENT runs.
        ...(runType === "FINAL_SETTLEMENT" && manualSettlementLines?.length ? { manualSettlementLines } : {}),
      }),
    onSuccess: (res: PayrollRunDTO) => {
      toast.success(`Draft run created for ${periodLabel(res.periodMonth, res.periodYear)}.`);
      handleNewOpenChange(false);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  // Memoized rows: data identity is structurally shared by React Query, and
  // the EMPTY_RUN_ROWS fallback is module-stable (was an inline empty-array
  // fallback — a fresh array every render while loading).
  const rows = useMemo(() => data?.rows ?? EMPTY_RUN_ROWS, [data]);
  // Pay-group names for the badge column (run DTO carries payGroupId only).
  // Shared cache entry with the Pay groups tab / new-run dialog; fails soft.
  const { data: payGroups, isError: payGroupsError } = useQuery({
    queryKey: PAY_GROUPS_QUERY_KEY,
    queryFn: loadPayGroups,
    retry: false,
  });
  const payGroupNameById = useMemo(
    () => new Map((payGroups ?? []).map((g) => [g.id, g.name])),
    [payGroups],
  );
  // Hide the F10 group/type columns entirely until the backend DTO carries
  // the fields on at least one row (graceful fallback for pre-R1 payloads).
  const hasRunType = useMemo(() => rows.some((r) => !!r.runType), [rows]);
  const hasPayGroup = useMemo(() => rows.some((r) => !!r.payGroupId), [rows]);
  const columns = useMemo(
    () =>
      buildRunColumns(payGroupNameById, payGroupsError).filter(
        (c) => (hasRunType || c.key !== "runTypeBadge") && (hasPayGroup || c.key !== "payGroupBadge"),
      ),
    [hasRunType, hasPayGroup, payGroupNameById, payGroupsError],
  );
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);
  const handleRowClick = useCallback(
    (r: PayrollRunDTO) => setSelectedId(r.id),
    [setSelectedId]
  );

  if (selectedId) {
    return (
      <RunDetail
        runId={selectedId}
        onBack={() => setSelectedId(null)}
        canProcess={canProcess}
        canApprove={canApprove}
        onCancelDraft={setCancelling}
        cancelling={cancelling}
        onConfirmCancel={async () => {
          if (!cancelling) return;
          try {
            await api.post(`/api/v1/tenant/payroll/runs/${cancelling.id}/cancel`);
            toast.success("Draft run cancelled — payslips deleted.");
            setCancelling(null);
            setSelectedId(null);
            invalidate();
          } catch (err) {
            toast.error((err as Error).message);
            throw err;
          }
        }}
      />
    );
  }

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between gap-2">
        <p className="text-sm text-muted-foreground">
          Each period creates a draft run with payslips for every active employee with a salary structure.
        </p>
        {canProcess && (
          <Button onClick={() => setNewOpen(true)}>
            <Plus className="mr-1.5 h-4 w-4" /> New run
          </Button>
        )}
      </div>

      <DataTable
        columns={columns}
        rows={rows}
        loading={isLoading}
        error={isError}
        onRetry={handleRetry}
        rowKey={runRowKey}
        onRowClick={handleRowClick}
        page={safePage}
        total={data?.total}
        pageSize={PAYROLL_RUNS_PAGE_SIZE}
        onPageChange={setPage}
        compact
        emptyTitle="No payroll runs yet"
        emptyDescription={canProcess ? "Create the first run to generate payslips for a period." : "Runs appear once payroll processing starts."}
        emptyAction={
          canProcess ? (
            <Button size="sm" onClick={() => setNewOpen(true)}>
              <Plus className="mr-1.5 h-4 w-4" /> Create first run
            </Button>
          ) : undefined
        }
      />

      <NewRunDialog open={effectiveNewOpen} onOpenChange={handleNewOpenChange} loading={create.isPending} onCreate={(m, y, lop, payGroupId, runType, manualSettlementLines) => create.mutate({ month: m, year: y, employeeLopDays: lop, payGroupId, runType, manualSettlementLines })} />
    </div>
  );
}
