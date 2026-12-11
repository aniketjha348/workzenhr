"use client";

// Letters — "Templates" admin tab (letters:manage), split from
// `letters-bits.tsx` (plan §6): template list + add/edit dialog with the
// placeholder catalog and sample-substitution preview.

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Pencil, Plus, Trash2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { LetterTemplateDTO } from "@/modules/documents/types";
import { useTenantSession } from "@/modules/auth/services/session-store.client";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { LetterKindBadge } from "./LetterKindBadge";
import { TemplateDialog, type TemplateForm } from "./LetterTemplateDialog";
import { TemplatePreviewDialog } from "./LetterTemplatePreviewDialog";

const EMPTY_TEMPLATE_ROWS: LetterTemplateDTO[] = [];
const letterTemplateRowKey = (t: LetterTemplateDTO) => t.id;

// ---------- Templates tab (letters:manage) ----------

export function LetterTemplatesTab() {
  const qc = useQueryClient();
  const session = useTenantSession();
  const tenantName = session?.tenant.name ?? "Your company";

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ["letters", "templates"],
    queryFn: () => api.get<{ rows: LetterTemplateDTO[] }>("/api/v1/tenant/letters/templates"),
  });
  const rows = useMemo(() => data?.rows ?? EMPTY_TEMPLATE_ROWS, [data]);
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const [dialogOpen, setDialogOpen] = useState(false);
  const [editing, setEditing] = useState<LetterTemplateDTO | null>(null);
  const [deleting, setDeleting] = useState<LetterTemplateDTO | null>(null);
  const [preview, setPreview] = useState<{ name: string; body: string } | null>(null);

  const save = useMutation({
    mutationFn: (form: TemplateForm) => {
      const payload = {
        name: form.name.trim(),
        kind: form.kind,
        body: form.body,
        requiresApproval: form.requiresApproval,
        active: form.active,
      };
      return editing
        ? api.patch(`/api/v1/tenant/letters/templates/${editing.id}`, payload)
        : api.post("/api/v1/tenant/letters/templates", payload);
    },
    onSuccess: () => {
      toast.success(editing ? "Template updated." : "Template created.");
      setDialogOpen(false);
      qc.invalidateQueries({ queryKey: ["letters"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const remove = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/tenant/letters/templates/${id}`),
    onSuccess: () => {
      toast.success("Template deleted.");
      setDeleting(null);
      qc.invalidateQueries({ queryKey: ["letters"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const columns = useMemo<Column<LetterTemplateDTO>[]>(() => [
    { key: "name", header: "Template", render: (t) => <span className="font-medium">{t.name}</span> },
    { key: "kind", header: "Kind", render: (t) => <LetterKindBadge kind={t.kind} /> },
    {
      key: "requiresApproval",
      header: "Flow",
      render: (t) => <span className="text-muted-foreground">{t.requiresApproval ? "Approve, then issue" : "Direct issue"}</span>,
    },
    {
      key: "active",
      header: "Status",
      render: (t) => <ActiveBadge active={t.active} />,
    },
    {
      key: "actions",
      header: "",
      className: "w-24 text-right",
      render: (t) => (
        <div className="flex justify-end gap-1">
          <Button
            variant="ghost"
            size="icon"
            className="h-8 w-8"
            aria-label={`Edit ${t.name}`}
            onClick={() => {
              setEditing(t);
              setDialogOpen(true);
            }}
          >
            <Pencil className="h-4 w-4" />
          </Button>
          <Button
            variant="ghost"
            size="icon"
            className="h-8 w-8 text-danger hover:text-danger dark:text-danger"
            aria-label={`Delete ${t.name}`}
            onClick={() => setDeleting(t)}
          >
            <Trash2 className="h-4 w-4" />
          </Button>
        </div>
      ),
    },
  ], [setEditing, setDialogOpen, setDeleting]);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="max-w-xl text-sm text-muted-foreground">
          Template bodies carry {"{{placeholders}}"} that are resolved from the employee record when HR issues a letter.
        </p>
        <Button
          onClick={() => {
            setEditing(null);
            setDialogOpen(true);
          }}
        >
          <Plus className="mr-1.5 h-4 w-4" /> Add template
        </Button>
      </div>

      <DataTable
        columns={columns}
        rows={rows}
        loading={isLoading}
        error={isError}
        onRetry={handleRetry}
        rowKey={letterTemplateRowKey}
        compact
        emptyTitle="No letter templates"
        emptyDescription="Create a reusable letter body with placeholders that HR can issue on request."
      />

      <TemplateDialog
        open={dialogOpen}
        onOpenChange={setDialogOpen}
        template={editing}
        loading={save.isPending}
        onSave={(form) => save.mutate(form)}
        onPreview={(name, body) => setPreview({ name, body })}
      />

      <TemplatePreviewDialog preview={preview} tenantName={tenantName} onClose={() => setPreview(null)} />

      <ConfirmDialog
        open={!!deleting}
        onOpenChange={(open) => !open && setDeleting(null)}
        title={`Delete "${deleting?.name ?? ""}"?`}
        description="Templates referenced by existing letter requests cannot be deleted."
        confirmLabel="Delete template"
        destructive
        onConfirm={() => {
          if (deleting) remove.mutate(deleting.id);
        }}
      />
    </div>
  );
}

function ActiveBadge({ active }: { active: boolean }) {
  return (
    <Badge
      variant="outline"
      className={
        active
          ? "bg-success-subtle text-success border-success/25"
          : "bg-neutral-subtle text-muted-foreground border-border dark:bg-neutral-subtle dark:text-neutral-foreground dark:border-border"
      }
    >
      {active ? "Active" : "Inactive"}
    </Badge>
  );
}
