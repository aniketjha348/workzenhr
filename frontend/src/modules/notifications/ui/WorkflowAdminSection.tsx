"use client";

// Workflow automations admin (V23) — rules list (enable/disable, edit,
// delete) and the executions audit list (status/rule filters sent to
// the backend executions endpoint) with a read-only JSON detail view.
// Every endpoint requires settings:manage server-side; queries stay
// disabled without it and the parent page hides these tabs entirely.
import { useMemo, useState, type ReactNode } from "react";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Eye, Pencil, Plus, Trash2 } from "lucide-react";
import { toast } from "sonner";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDateTime, statusLabel } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";
import type { WorkflowExecutionDTO, WorkflowRuleDTO } from "@/modules/notifications/types";
import {
  WORKFLOWS_KEY, WORKFLOWS_URL, WORKFLOW_EXECUTIONS_KEY, WorkflowRuleDialog,
} from "./WorkflowRuleDialog";

function IconButton({
  label, destructive, onClick, children,
}: {
  label: string;
  destructive?: boolean;
  onClick: () => void;
  children: ReactNode;
}) {
  return (
    <button
      type="button"
      onClick={(e) => { e.stopPropagation(); onClick(); }}
      title={label}
      aria-label={label}
      className={cn(
        "rounded-md border bg-card p-1.5 text-muted-foreground hover:bg-muted hover:text-foreground",
        destructive && "hover:text-danger dark:hover:text-danger"
      )}
    >
      {children}
    </button>
  );
}

function actionCount(actionsJson: string): number {
  try {
    const parsed: unknown = JSON.parse(actionsJson);
    return Array.isArray(parsed) ? parsed.length : 0;
  } catch {
    return 0;
  }
}

const ruleRowKey = (r: WorkflowRuleDTO) => r.id;
const executionRowKey = (e: WorkflowExecutionDTO) => e.id;
const EMPTY_RULES: WorkflowRuleDTO[] = [];
const EMPTY_EXECUTIONS: WorkflowExecutionDTO[] = [];

// --------------------------------------------------------------------- rules

export function WorkflowRulesSection({ canManage }: { canManage: boolean }) {
  const qc = useQueryClient();
  const [dialog, setDialog] = useState<{ open: boolean; initial: WorkflowRuleDTO | null }>({ open: false, initial: null });
  const [deleteTarget, setDeleteTarget] = useState<WorkflowRuleDTO | null>(null);

  const query = useQuery<WorkflowRuleDTO[]>({
    queryKey: WORKFLOWS_KEY,
    queryFn: () => api.get<WorkflowRuleDTO[]>(WORKFLOWS_URL),
    enabled: canManage,
  });
  const rules = query.data ?? [];

  const setEnabled = useMutation({
    mutationFn: (vars: { id: string; enabled: boolean }) =>
      api.post<WorkflowRuleDTO>(`${WORKFLOWS_URL}/${vars.id}/${vars.enabled ? "enable" : "disable"}`),
    onSuccess: (_data, vars) => {
      toast.success(vars.enabled ? "Rule enabled" : "Rule disabled");
      void qc.invalidateQueries({ queryKey: WORKFLOWS_KEY });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const remove = useMutation({
    mutationFn: (id: string) => api.del<WorkflowRuleDTO>(`${WORKFLOWS_URL}/${id}`),
    onSuccess: () => {
      toast.success("Rule deleted");
      void qc.invalidateQueries({ queryKey: WORKFLOWS_KEY });
      setDeleteTarget(null);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const setEnabledPending = setEnabled.isPending;
  const setEnabledId = setEnabled.variables?.id;
  const mutateSetEnabled = setEnabled.mutate;
  const columns = useMemo<Column<WorkflowRuleDTO>[]>(() => [
    { key: "name", header: "Name", render: (r) => <span className="font-medium">{r.name}</span> },
    {
      key: "eventType", header: "Event",
      render: (r) => <Badge variant="outline" className="font-mono text-xs">{r.eventType}</Badge>,
    },
    { key: "actionCount", header: "Actions", className: "text-right", render: (r) => actionCount(r.actionsJson) },
    {
      key: "enabled", header: "Enabled",
      render: (r) => (
        <Switch
          checked={r.enabled}
          disabled={setEnabledPending && setEnabledId === r.id}
          aria-label={`${r.enabled ? "Disable" : "Enable"} ${r.name}`}
          onCheckedChange={(checked) => mutateSetEnabled({ id: r.id, enabled: checked })}
        />
      ),
    },
    { key: "updated", header: "Updated", render: (r) => fmtDateTime(r.updatedAt) },
    {
      key: "actions", header: "", className: "w-20",
      render: (r) => (
        <div className="flex justify-end gap-1">
          <IconButton label={`Edit ${r.name}`} onClick={() => setDialog({ open: true, initial: r })}>
            <Pencil className="h-3.5 w-3.5" />
          </IconButton>
          <IconButton label={`Delete ${r.name}`} destructive onClick={() => setDeleteTarget(r)}>
            <Trash2 className="h-3.5 w-3.5" />
          </IconButton>
        </div>
      ),
    },
  ], [setEnabledPending, setEnabledId, mutateSetEnabled]);

  if (!canManage) {
    return <RestrictedState what="manage workflow automations — this needs the settings:manage permission" />;
  }

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm text-muted-foreground">
          {rules.length} rule{rules.length === 1 ? "" : "s"} — enabled rules run on matching events.
        </p>
        <Button size="sm" onClick={() => setDialog({ open: true, initial: null })}>
          <Plus className="mr-1.5 h-3.5 w-3.5" /> New rule
        </Button>
      </div>
      <DataTable
        columns={columns}
        rows={rules}
        rowKey={ruleRowKey}
        loading={query.isLoading}
        error={query.isError}
        onRetry={() => void query.refetch()}
        emptyTitle="No workflow rules yet"
        emptyDescription="Rules react to events like leave.decided or payroll.run.paid with email, webhook or notification actions."
      />
      <WorkflowRuleDialog
        open={dialog.open}
        onOpenChange={(o) => setDialog((s) => ({ ...s, open: o }))}
        initial={dialog.initial}
      />
      <ConfirmDialog
        open={Boolean(deleteTarget)}
        onOpenChange={(o) => { if (!o) setDeleteTarget(null); }}
        title={`Delete "${deleteTarget?.name ?? ""}"?`}
        description="The rule stops firing immediately. Past execution records are kept for audit. You can not undo this action."
        confirmLabel="Delete"
        destructive
        onConfirm={async () => { if (deleteTarget) await remove.mutateAsync(deleteTarget.id); }}
      />
    </div>
  );
}

// ---------------------------------------------------------------- executions

const EXECUTION_STYLES: Record<string, string> = {
  ACTIONS_DONE: "bg-success-subtle text-success border-success/25",
  PARTIAL_FAILURE: "bg-danger-subtle text-danger border-danger/25",
  SKIPPED_NO_MATCH: "bg-warning-subtle text-warning border-warning/30",
  EVALUATED: "bg-neutral-subtle text-muted-foreground border-border dark:bg-neutral-subtle dark:text-muted-foreground dark:border-border",
};

const EXECUTION_STATUS_OPTIONS = ["EVALUATED", "SKIPPED_NO_MATCH", "ACTIONS_DONE", "PARTIAL_FAILURE"] as const;
/** Sentinel for the "no filter" select value (Radix Select forbids ""). */
const EXECUTION_FILTER_ALL = "ALL";

function ExecutionStatusBadge({ status }: { status: string }) {
  return (
    <Badge
      variant="outline"
      className={cn(
        "font-medium",
        EXECUTION_STYLES[status] ?? "bg-neutral-subtle text-muted-foreground border-border dark:bg-neutral-subtle dark:text-muted-foreground dark:border-border"
      )}
    >
      {statusLabel(status)}
    </Badge>
  );
}

function prettyJson(text: string | null): string {
  if (!text) return "—";
  try {
    return JSON.stringify(JSON.parse(text) as unknown, null, 2);
  } catch {
    return text;
  }
}

export function WorkflowExecutionsSection({ canManage }: { canManage: boolean }) {
  const [selected, setSelected] = useState<WorkflowExecutionDTO | null>(null);
  const [statusFilter, setStatusFilter] = useState<string>(EXECUTION_FILTER_ALL);
  const [ruleFilter, setRuleFilter] = useState<string>(EXECUTION_FILTER_ALL);

  const rulesQuery = useQuery<WorkflowRuleDTO[]>({
    queryKey: WORKFLOWS_KEY,
    queryFn: () => api.get<WorkflowRuleDTO[]>(WORKFLOWS_URL),
    enabled: canManage,
  });
  const ruleNames = useMemo(() => {
    const map = new Map<string, string>();
    for (const r of rulesQuery.data ?? []) map.set(r.id, r.name);
    return map;
  }, [rulesQuery.data]);

  // Server-side filters (Wave T4): WorkflowController.listExecutions
  // accepts optional `ruleId`/`status` alongside `limit`; `status` must
  // name a WorkflowExecutionStatus (the select only offers those).
  const statusParam = statusFilter === EXECUTION_FILTER_ALL ? null : statusFilter;
  const ruleParam = ruleFilter === EXECUTION_FILTER_ALL ? null : ruleFilter;

  const query = useQuery<WorkflowExecutionDTO[]>({
    queryKey: [...WORKFLOW_EXECUTIONS_KEY, ruleParam, statusParam],
    queryFn: () => {
      const params = new URLSearchParams({ limit: "50" });
      if (ruleParam) params.set("ruleId", ruleParam);
      if (statusParam) params.set("status", statusParam);
      return api.get<WorkflowExecutionDTO[]>(`${WORKFLOWS_URL}/executions?${params.toString()}`);
    },
    enabled: canManage,
    placeholderData: keepPreviousData,
  });
  const rows = query.data ?? EMPTY_EXECUTIONS;
  const rulesList = rulesQuery.data ?? EMPTY_RULES;

  const filtersActive = statusParam !== null || ruleParam !== null;
  const clearFilters = () => {
    setStatusFilter(EXECUTION_FILTER_ALL);
    setRuleFilter(EXECUTION_FILTER_ALL);
  };

  const columns = useMemo<Column<WorkflowExecutionDTO>[]>(() => [
    { key: "createdAt", header: "Time", render: (e) => fmtDateTime(e.createdAt) },
    {
      key: "eventType", header: "Event",
      render: (e) => <Badge variant="outline" className="font-mono text-xs">{e.eventType}</Badge>,
    },
    {
      key: "rule", header: "Rule",
      render: (e) => ruleNames.get(e.ruleId) ?? <span className="font-mono text-xs">{e.ruleId}</span>,
    },
    { key: "status", header: "Status", render: (e) => <ExecutionStatusBadge status={e.status} /> },
    {
      key: "actions", header: "", className: "w-12",
      render: (e) => (
        <div className="flex justify-end">
          <IconButton label="View execution detail" onClick={() => setSelected(e)}>
            <Eye className="h-3.5 w-3.5" />
          </IconButton>
        </div>
      ),
    },
  ], [ruleNames]);

  if (!canManage) {
    return <RestrictedState what="view workflow executions — this needs the settings:manage permission" />;
  }

  return (
    <div className="space-y-4">
      <p className="text-sm text-muted-foreground">
        Most recent 50 evaluations. Only matched (or malformed) rules are recorded — valid non-matches write no row.
        Filters apply on the server.
      </p>
      <div className="flex flex-wrap items-center gap-2">
        <Select value={statusFilter} onValueChange={setStatusFilter}>
          <SelectTrigger aria-label="Filter by status" className="w-52">
            <SelectValue placeholder="All statuses" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value={EXECUTION_FILTER_ALL}>All statuses</SelectItem>
            {EXECUTION_STATUS_OPTIONS.map((s) => (
              <SelectItem key={s} value={s}>{statusLabel(s)}</SelectItem>
            ))}
          </SelectContent>
        </Select>
        <Select value={ruleFilter} onValueChange={setRuleFilter}>
          <SelectTrigger aria-label="Filter by rule" className="w-64">
            <SelectValue placeholder="All rules" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value={EXECUTION_FILTER_ALL}>All rules</SelectItem>
            {rulesList.map((r) => (
              <SelectItem key={r.id} value={r.id}>{r.name}</SelectItem>
            ))}
          </SelectContent>
        </Select>
        {filtersActive && (
          <Button type="button" variant="ghost" size="sm" onClick={clearFilters}>
            Clear filters
          </Button>
        )}
      </div>
      <DataTable
        columns={columns}
        rows={rows}
        rowKey={executionRowKey}
        loading={query.isLoading}
        error={query.isError}
        onRetry={() => void query.refetch()}
        onRowClick={setSelected}
        emptyTitle={filtersActive ? "No executions match the filters" : "No executions yet"}
        emptyDescription={
          filtersActive
            ? "Try a different status or rule, or clear the filters."
            : "When a workflow rule fires, its audit record appears here."
        }
      />
      <Dialog open={Boolean(selected)} onOpenChange={(o) => { if (!o) setSelected(null); }}>
        <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
          <DialogHeader>
            <DialogTitle>Execution detail</DialogTitle>
            <DialogDescription>
              {selected ? `${ruleNames.get(selected.ruleId) ?? selected.ruleId} · ${selected.eventType} · ${fmtDateTime(selected.createdAt)}` : ""}
            </DialogDescription>
          </DialogHeader>
          {selected && (
            <div className="space-y-4">
              <div className="flex flex-wrap items-center gap-2">
                <ExecutionStatusBadge status={selected.status} />
                <span className="font-mono text-xs text-muted-foreground">{selected.id}</span>
              </div>
              <div className="space-y-1.5">
                <h3 className="text-sm font-semibold">Payload</h3>
                <pre className="max-h-64 overflow-auto rounded-md bg-muted p-3 text-xs">{prettyJson(selected.payloadJson)}</pre>
              </div>
              <div className="space-y-1.5">
                <h3 className="text-sm font-semibold">Detail</h3>
                <pre className="max-h-64 overflow-auto rounded-md bg-muted p-3 text-xs">{prettyJson(selected.detailJson)}</pre>
              </div>
            </div>
          )}
        </DialogContent>
      </Dialog>
    </div>
  );
}
