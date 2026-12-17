"use client";

// WorkZen HR — Onboarding & Exit: exit-flow configs section (V14), shown
// at the foot of the Exits tab. Per-exit-type clearance flows with the
// single-active-per-type rule enforced server-side (activating deactivates
// the incumbent). Create/edit via ExitFlowFormDialog; steps are stored as
// a JSON array string.

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { ListChecks, Pencil, Plus, Trash2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { cn } from "@/shared/utils/cn";
import { ExportButton, type ExportColumn } from "@/components/export/export-button";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { exitTypeLabel } from "./exit-constants";
import { ExitFlowFormDialog, type ExitFlowForm } from "./ExitFlowFormDialog";
import {
  EXIT_FLOWS_URL,
  parseClearanceSteps,
  type ExitFlowConfigDto,
} from "./lifecycle-v14-types";

const FLOW_EXPORT_COLUMNS: ExportColumn<ExitFlowConfigDto>[] = [
  { key: "name", label: "Flow" },
  { key: "exitType", label: "Exit type", format: (_v, r) => exitTypeLabel(r.exitType) },
  { key: "clearanceSteps", label: "Clearance steps", format: (_v, r) => parseClearanceSteps(r.clearanceSteps).steps.length },
  { key: "isActive", label: "Status", format: (_v, r) => (r.isActive ? "Active" : "Inactive") },
];

const EMPTY_FLOW_ROWS: ExitFlowConfigDto[] = [];
const flowRowKey = (f: ExitFlowConfigDto) => f.id;

export function ExitFlowsSection() {
  const qc = useQueryClient();
  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<ExitFlowConfigDto | null>(null);
  const [deleting, setDeleting] = useState<ExitFlowConfigDto | null>(null);

  const { data, isLoading, isError, error, refetch } = useQuery({
    queryKey: ["lifecycle", "exit-flows"],
    queryFn: () => api.get<{ rows: ExitFlowConfigDto[] }>(EXIT_FLOWS_URL),
  });
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const invalidate = useCallback(() => {
    void qc.invalidateQueries({ queryKey: ["lifecycle", "exit-flows"] });
  }, [qc]);

  const save = useMutation({
    mutationFn: ({ id, form }: { id: string | null; form: ExitFlowForm }) => {
      const body = {
        exitType: form.exitType,
        name: form.name,
        clearanceSteps: form.clearanceStepsJson,
        isActive: form.isActive,
      };
      return id ? api.patch(`${EXIT_FLOWS_URL}/${id}`, body) : api.post(EXIT_FLOWS_URL, body);
    },
    onSuccess: (_d, vars) => {
      toast.success(vars.id ? "Exit flow updated." : "Exit flow created.");
      setFormOpen(false);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const toggleActive = useMutation({
    mutationFn: (flow: ExitFlowConfigDto) =>
      api.patch(`${EXIT_FLOWS_URL}/${flow.id}`, { isActive: !flow.isActive }),
    onSuccess: (_d, flow) => {
      toast.success(flow.isActive ? "Exit flow deactivated." : "Exit flow activated — it now seeds new exits of this type.");
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const remove = useMutation({
    mutationFn: (id: string) => api.del(`${EXIT_FLOWS_URL}/${id}`),
    onSuccess: () => {
      toast.success("Exit flow deleted.");
      setDeleting(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const rows = data?.rows ?? EMPTY_FLOW_ROWS;

  const columns = useMemo<Column<ExitFlowConfigDto>[]>(
    () => [
      {
        key: "flow",
        header: "Flow",
        render: (f) => (
          <div className="min-w-0 max-w-72">
            <p className="truncate font-medium">{f.name}</p>
            <p className="mt-0.5 text-xs text-muted-foreground">{exitTypeLabel(f.exitType)}</p>
          </div>
        ),
      },
      {
        key: "steps",
        header: "Clearance steps",
        render: (f) => {
          const { steps, rawOk } = parseClearanceSteps(f.clearanceSteps);
          return rawOk ? (
            <span className="tabular-nums">{steps.length}</span>
          ) : (
            <Badge variant="outline" className="font-medium">Unparsed JSON</Badge>
          );
        },
      },
      {
        key: "active",
        header: "Status",
        render: (f) => <StatusBadge value={f.isActive ? "ACTIVE" : "DISABLED"} />,
      },
      {
        key: "actions",
        header: "",
        className: "min-w-52",
        render: (f) => (
          <div className="flex items-center justify-end gap-1.5">
            <Button
              variant="outline"
              size="sm"
              disabled={toggleActive.isPending}
              onClick={() => toggleActive.mutate(f)}
            >
              {f.isActive ? "Deactivate" : "Activate"}
            </Button>
            <Button
              variant="ghost"
              size="icon"
              className="h-8 w-8"
              aria-label={`Edit ${f.name}`}
              onClick={() => {
                setEditing(f);
                setFormOpen(true);
              }}
            >
              <Pencil className="h-3.5 w-3.5" />
            </Button>
            <Button
              variant="ghost"
              size="icon"
              className={cn("h-8 w-8 text-muted-foreground hover:text-danger dark:hover:text-danger")}
              aria-label={`Delete ${f.name}`}
              onClick={() => setDeleting(f)}
            >
              <Trash2 className="h-3.5 w-3.5" />
            </Button>
          </div>
        ),
      },
    ],
    [toggleActive, setEditing, setFormOpen, setDeleting]
  );

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-sm font-semibold">Exit flow configs</h2>
          <p className="text-sm text-muted-foreground">
            The active flow per exit type seeds the clearance checklist when an exit is initiated.
          </p>
        </div>
        <Button
          size="sm"
          onClick={() => {
            setEditing(null);
            setFormOpen(true);
          }}
        >
          <Plus className="mr-1.5 h-4 w-4" /> Add exit flow
        </Button>
      </div>

      {isError ? (
        <InlineErrorMessage message={error.message} error={error} onRetry={handleRetry} />
      ) : (
        <DataTable
          columns={columns}
          rows={rows}
          loading={isLoading}
          rowKey={flowRowKey}
          compact
          exportSlot={
            <ExportButton rows={rows} columns={FLOW_EXPORT_COLUMNS} filename="exit-flows.csv" formats={["csv", "excel"]} />
          }
          emptyState={
            <EmptyState
              icon={ListChecks}
              title="No exit flow configs yet"
              description="Define per-type clearance flows (resignation, termination…) — the active one seeds offboarding checklists."
              action={
                <Button
                  onClick={() => {
                    setEditing(null);
                    setFormOpen(true);
                  }}
                >
                  <Plus className="mr-1.5 h-4 w-4" /> Add exit flow
                </Button>
              }
            />
          }
        />
      )}

      <ExitFlowFormDialog
        flow={editing}
        open={formOpen}
        onOpenChange={setFormOpen}
        loading={save.isPending}
        onSubmit={(form) => save.mutate({ id: editing?.id ?? null, form })}
      />

      <ConfirmDialog
        open={Boolean(deleting)}
        onOpenChange={(o) => !o && setDeleting(null)}
        title={`Delete "${deleting?.name ?? ""}"?`}
        description="The flow config is removed. Exits already initiated keep the checklist they were seeded with."
        confirmLabel="Delete flow"
        destructive
        onConfirm={async () => {
          if (deleting) await remove.mutateAsync(deleting.id);
        }}
      />
    </div>
  );
}
