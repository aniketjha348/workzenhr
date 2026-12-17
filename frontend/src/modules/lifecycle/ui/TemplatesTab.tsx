"use client";

// WorkZen HR â€” Onboarding & Exit: Templates tab. Split from
// lifecycle-bits.tsx (Wave 10, plan Â§6); the page shell, Onboarding and
// Probation tabs live in LifecyclePage.tsx and the Exits tab in ExitsTab.tsx.

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { ListChecks, Pencil, Plus, Trash2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { HrTaskTemplateV14 } from "./lifecycle-v14-types";
import { statusStyle } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";
import { ExportButton, type ExportColumn } from "@/components/export/export-button";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { CategoryChip } from "./CategoryChip";
import { TemplateFormDialog, type TemplateForm } from "./TemplateFormDialog";

const TEMPLATES_URL = "/api/v1/tenant/lifecycle/templates";

// ---------- Templates tab ----------

const KIND_OPTIONS = [
  { value: "ONBOARDING", label: "Onboarding" },
  { value: "EXIT", label: "Exit" },
];

const TEMPLATE_EXPORT_COLUMNS: ExportColumn<HrTaskTemplateV14>[] = [
  { key: "title", label: "Title" },
  { key: "kind", label: "Kind", format: (v) => (v === "ONBOARDING" ? "Onboarding" : "Exit") },
  { key: "category", label: "Category" },
  { key: "offsetDays", label: "Offset days" },
  { key: "active", label: "Status", format: (_v, r) => (r.active ? "Active" : "Inactive") },
  { key: "mandatory", label: "Mandatory", format: (_v, r) => (r.mandatory ? "Yes" : "No") },
];

const EMPTY_TEMPLATE_ROWS: HrTaskTemplateV14[] = [];
const templateRowKey = (t: HrTaskTemplateV14) => t.id;

function KindBadge({ kind }: { kind: string }) {
  const onboarding = kind === "ONBOARDING";
  return (
    <Badge
      variant="outline"
      className={
        onboarding
          ? "border-info/25 bg-info-subtle text-info dark:border-info/25 dark:bg-info-subtle dark:text-info"
          : "border-warning/30 bg-warning-subtle text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning"
      }
    >
      {onboarding ? "Onboarding" : "Exit"}
    </Badge>
  );
}

export function TemplatesTab() {
  const qc = useQueryClient();
  const [kind, setKind] = useState("ALL");
  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<HrTaskTemplateV14 | null>(null);
  const [deleting, setDeleting] = useState<HrTaskTemplateV14 | null>(null);

  const { data, isLoading, isError, error, refetch } = useQuery({
    queryKey: ["lifecycle", "templates"],
    queryFn: () => api.get<{ rows: HrTaskTemplateV14[] }>(TEMPLATES_URL),
  });
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const save = useMutation({
    mutationFn: ({ id, form }: { id: string | null; form: TemplateForm }) => {
      const body = {
        kind: form.kind,
        title: form.title.trim(),
        description: form.description.trim() || null,
        category: form.category,
        offsetDays: Number(form.offsetDays) || 0,
        active: form.active,
        mandatory: form.mandatory,
        remindBeforeDays: form.remindBeforeDays.trim() === "" ? null : Number(form.remindBeforeDays),
      };
      return id ? api.patch(`${TEMPLATES_URL}/${id}`, body) : api.post(TEMPLATES_URL, body);
    },
    onSuccess: (_d, vars) => {
      toast.success(vars.id ? "Template updated." : "Template created.");
      setFormOpen(false);
      void qc.invalidateQueries({ queryKey: ["lifecycle"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const remove = useMutation({
    mutationFn: (id: string) => api.del(`${TEMPLATES_URL}/${id}`),
    onSuccess: () => {
      toast.success("Template deleted.");
      setDeleting(null);
      void qc.invalidateQueries({ queryKey: ["lifecycle"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const rows = useMemo(
    () => (data?.rows ?? EMPTY_TEMPLATE_ROWS).filter((t) => kind === "ALL" || t.kind === kind),
    [data, kind],
  );

  // Tier B: the actions column captures only the stable `setEditing` /
  // `setFormOpen` / `setDeleting` setters; every other render references
  // only module imports / local module components (KindBadge, CategoryChip).
  const columns = useMemo<Column<HrTaskTemplateV14>[]>(
    () => [
      {
        key: "template",
        header: "Template",
        render: (t) => (
          <div className="min-w-0 max-w-72">
            <p className="truncate font-medium">{t.title}</p>
            {t.description && <p className="mt-0.5 line-clamp-1 text-xs text-muted-foreground">{t.description}</p>}
            {(t.mandatory || t.remindBeforeDays != null || t.versionNo != null || t.dependsOnTemplateId) && (
              <div className="mt-1.5 flex flex-wrap gap-1">
                {t.mandatory && (
                  <Badge variant="outline" className="border-warning/30 bg-warning-subtle font-medium text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning">
                    Mandatory
                  </Badge>
                )}
                {t.remindBeforeDays != null && (
                  <Badge variant="outline" className="font-medium">
                    Remind {t.remindBeforeDays}d before
                  </Badge>
                )}
                {t.versionNo != null && <Badge variant="outline" className="font-medium">v{t.versionNo}</Badge>}
                {t.dependsOnTemplateId && (
                  <Badge variant="outline" className="font-medium" title="Runs after its prerequisite template task">
                    After prerequisite
                  </Badge>
                )}
              </div>
            )}
          </div>
        ),
      },
      { key: "kind", header: "Kind", render: (t) => <KindBadge kind={t.kind} /> },
      { key: "category", header: "Category", render: (t) => <CategoryChip category={t.category} /> },
      {
        key: "offset",
        header: "Offset",
        render: (t) => {
          const abs = Math.abs(t.offsetDays);
          const sign = t.offsetDays < 0 ? "−" : "+";
          const base = t.kind === "ONBOARDING" ? "joining" : "LWD";
          return (
            <div className="min-w-0">
              <p className="tabular-nums">
                {sign}
                {abs}d
              </p>
              <p className="text-xs text-muted-foreground">
                due = {base} {sign} {abs}d
              </p>
            </div>
          );
        },
      },
      {
        key: "active",
        header: "Status",
        render: (t) => (
          <Badge variant="outline" className={cn("font-medium", statusStyle(t.active ? "ACTIVE" : "DISABLED"))}>
            {t.active ? "Active" : "Inactive"}
          </Badge>
        ),
      },
      {
        key: "actions",
        header: "",
        className: "w-24",
        render: (t) => (
          <div className="flex items-center justify-end gap-1">
            <Button
              variant="ghost"
              size="icon"
              className="h-8 w-8"
              aria-label={`Edit ${t.title}`}
              onClick={() => {
                setEditing(t);
                setFormOpen(true);
              }}
            >
              <Pencil className="h-3.5 w-3.5" />
            </Button>
            <Button
              variant="ghost"
              size="icon"
              className="h-8 w-8 text-muted-foreground hover:text-danger dark:hover:text-danger"
              aria-label={`Delete ${t.title}`}
              onClick={() => setDeleting(t)}
            >
              <Trash2 className="h-3.5 w-3.5" />
            </Button>
          </div>
        ),
      },
    ],
    [setEditing, setFormOpen, setDeleting],
  );

  return (
    <div className="space-y-4">
      <p className="text-sm text-muted-foreground">
        Templates generate checklist tasks automatically — onboarding tasks when an employee is added (due = joining
        date + offset days) and offboarding tasks when an exit is initiated (due = last working day + offset days).
      </p>
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <FilterSelect
          label="Kind"
          value={kind}
          onChange={setKind}
          options={KIND_OPTIONS}
          placeholder="All kinds"
          className="sm:w-56"
        />
        <Button
          onClick={() => {
            setEditing(null);
            setFormOpen(true);
          }}
        >
          <Plus className="mr-1.5 h-4 w-4" /> Add template
        </Button>
      </div>
      {isError ? (
        <InlineErrorMessage message={error.message} error={error} onRetry={handleRetry} />
      ) : (
        <DataTable
          columns={columns}
          rows={rows}
          loading={isLoading}
          rowKey={templateRowKey}
          compact
          exportSlot={
            <ExportButton rows={rows} columns={TEMPLATE_EXPORT_COLUMNS} filename="task-templates.csv" formats={["csv", "excel"]} />
          }
        emptyState={
          <EmptyState
            icon={ListChecks}
            title={kind === "ALL" ? "No task templates yet" : `No ${kind === "ONBOARDING" ? "onboarding" : "exit"} templates`}
            description="Templates automate checklist creation for new joiners and exiting employees."
            action={
              <Button
                onClick={() => {
                  setEditing(null);
                  setFormOpen(true);
                }}
              >
                <Plus className="mr-1.5 h-4 w-4" /> Add template
              </Button>
            }
          />
        }
        />
      )}

      <TemplateFormDialog
        open={formOpen}
        onOpenChange={setFormOpen}
        template={editing}
        loading={save.isPending}
        onSave={(form) => save.mutate({ id: editing?.id ?? null, form })}
      />

      <ConfirmDialog
        open={Boolean(deleting)}
        onOpenChange={(o) => !o && setDeleting(null)}
        title={`Delete "${deleting?.title ?? ""}"?`}
        description="The template is removed. Checklists already generated from it are not affected."
        confirmLabel="Delete template"
        destructive
        onConfirm={async () => {
          if (deleting) await remove.mutateAsync(deleting.id);
        }}
      />
    </div>
  );
}
