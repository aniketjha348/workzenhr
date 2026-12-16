"use client";

// Organization — custom field definitions admin (V24). Self-contained
// section for the Organization page's "Custom fields" tab: list (incl.
// inactive), create/edit dialog, activate/deactivate toggle and soft
// delete. Endpoints: GET/POST /employees/custom-fields/defs,
// PATCH/DELETE /employees/custom-fields/defs/{id} (employees:read to
// list, employees:write to mutate). fieldKey/fieldType are immutable
// after create, so PATCH bodies omit them entirely (null = no change).
// Section (V33) is the first optional-text patch field: null = unchanged,
// an explicit blank string clears to null (default "Details"), any other
// value is trimmed and stored — the edit dialog therefore always sends
// section (trimmed, possibly "").
import { useMemo, useState, type ReactNode } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Pencil, Plus, Trash2, X } from "lucide-react";
import { toast } from "sonner";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { Input } from "@/components/ui/input";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { Field } from "@/components/shared/Field";
import { FormDialog } from "@/components/shared/FormDialog";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { statusLabel } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { CustomFieldDefDTO } from "@/modules/employees/types";

export const CUSTOM_FIELD_DEFS_KEY = ["tenant", "employees", "custom-fields", "defs"] as const;
const DEFS_URL = "/api/v1/tenant/employees/custom-fields/defs";
const FIELD_KEY_RE = /^[a-z][a-z0-9_]*$/;

const FIELD_TYPE_OPTIONS = ["TEXT", "TEXTAREA", "NUMBER", "DATE", "BOOLEAN", "SELECT"] as const;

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
      onClick={(e) => { e.stopPropagation(); onClick(); }}
      title={label}
      aria-label={label}
      className={cn(
        "rounded-md border bg-card p-1.5 text-muted-foreground hover:bg-muted hover:text-foreground",
        destructive && "hover:text-danger"
      )}
    >
      {children}
    </button>
  );
}

const defRowKey = (d: CustomFieldDefDTO) => d.id;

export function CustomFieldsDefsAdmin() {
  const permissions = usePermissions();
  const canRead = hasPerm(permissions, "employees:read");
  const canWrite = hasPerm(permissions, "employees:write");

  const qc = useQueryClient();
  const [dialog, setDialog] = useState<{ open: boolean; initial: CustomFieldDefDTO | null }>({ open: false, initial: null });
  const [deleteTarget, setDeleteTarget] = useState<CustomFieldDefDTO | null>(null);

  const query = useQuery<CustomFieldDefDTO[]>({
    queryKey: CUSTOM_FIELD_DEFS_KEY,
    queryFn: () => api.get<CustomFieldDefDTO[]>(DEFS_URL),
    enabled: canRead,
  });
  const rows = query.data ?? [];
  // Quota indicator: the defs response (List<CustomFieldDefDTO>) exposes no
  // active-definition limit (backend tier limit is internal, surfaced only
  // in the 409 message), so show the active count only — no limit claim.
  const activeCount = rows.filter((d) => d.active).length;

  const setActive = useMutation({
    mutationFn: (vars: { id: string; active: boolean }) =>
      api.patch<CustomFieldDefDTO>(`${DEFS_URL}/${vars.id}`, { active: vars.active }),
    onSuccess: (_data, vars) => {
      toast.success(vars.active ? "Custom field activated" : "Custom field deactivated");
      void qc.invalidateQueries({ queryKey: CUSTOM_FIELD_DEFS_KEY });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const remove = useMutation({
    mutationFn: (id: string) => api.del<boolean>(`${DEFS_URL}/${id}`),
    onSuccess: () => {
      toast.success("Custom field deleted");
      void qc.invalidateQueries({ queryKey: CUSTOM_FIELD_DEFS_KEY });
      setDeleteTarget(null);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const setActivePending = setActive.isPending;
  const setActiveId = setActive.variables?.id;
  const mutateSetActive = setActive.mutate;
  const columns = useMemo<Column<CustomFieldDefDTO>[]>(() => [
    { key: "label", header: "Label", render: (d) => <span className="font-medium">{d.label}</span> },
    { key: "fieldKey", header: "Key", render: (d) => <span className="font-mono text-xs">{d.fieldKey}</span> },
    {
      key: "fieldType", header: "Type",
      render: (d) => <Badge variant="outline" className="text-xs">{statusLabel(d.fieldType)}</Badge>,
    },
    {
      key: "section", header: "Section",
      render: (d) =>
        d.section?.trim() ? (
          <Badge variant="outline" className="text-xs">{d.section.trim()}</Badge>
        ) : (
          <span className="text-muted-foreground">—</span>
        ),
    },
    {
      key: "flags", header: "Flags",
      render: (d) => (
        <span className="flex flex-wrap gap-1">
          {d.required && <Badge variant="secondary" className="text-xs">Required</Badge>}
          {d.sensitive && <Badge variant="secondary" className="text-xs">Sensitive</Badge>}
          {!d.required && !d.sensitive && "—"}
        </span>
      ),
    },
    { key: "sortOrder", header: "Sort", className: "text-right", render: (d) => d.sortOrder ?? 0 },
    {
      key: "active", header: "Active",
      render: (d) =>
        canWrite ? (
          <Switch
            checked={d.active}
            disabled={setActivePending && setActiveId === d.id}
            aria-label={`${d.active ? "Deactivate" : "Activate"} ${d.label}`}
            onCheckedChange={(checked) => mutateSetActive({ id: d.id, active: checked })}
          />
        ) : d.active ? (
          <Badge variant="secondary" className="text-xs">Active</Badge>
        ) : (
          <span className="text-muted-foreground">Inactive</span>
        ),
    },
    ...(canWrite
      ? [{
          key: "actions",
          header: "",
          className: "w-20",
          render: (d: CustomFieldDefDTO) => (
            <div className="flex justify-end gap-1">
              <IconButton label={`Edit ${d.label}`} onClick={() => setDialog({ open: true, initial: d })}>
                <Pencil className="h-3.5 w-3.5" />
              </IconButton>
              <IconButton label={`Delete ${d.label}`} destructive onClick={() => setDeleteTarget(d)}>
                <Trash2 className="h-3.5 w-3.5" />
              </IconButton>
            </div>
          ),
        } as Column<CustomFieldDefDTO>]
      : []),
  ], [canWrite, setActivePending, setActiveId, mutateSetActive]);

  if (!canRead) {
    return <RestrictedState what="view employee custom fields — this needs the employees:read permission" />;
  }

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm text-muted-foreground">
          {activeCount} active field{activeCount === 1 ? "" : "s"} ({rows.length} total) — active fields appear on every employee profile.
        </p>
        {canWrite && (
          <Button size="sm" onClick={() => setDialog({ open: true, initial: null })}>
            <Plus className="mr-1.5 h-3.5 w-3.5" /> Add custom field
          </Button>
        )}
      </div>
      <DataTable
        columns={columns}
        rows={rows}
        rowKey={defRowKey}
        loading={query.isLoading}
        error={query.isError}
        onRetry={() => void query.refetch()}
        emptyTitle="No custom fields yet"
        emptyDescription="Define extra employee fields (text, number, date, yes/no or a dropdown) that appear on profiles."
      />

      <CustomFieldDefDialog
        open={dialog.open}
        onOpenChange={(o) => setDialog((s) => ({ ...s, open: o }))}
        initial={dialog.initial}
      />
      <ConfirmDialog
        open={Boolean(deleteTarget)}
        onOpenChange={(o) => { if (!o) setDeleteTarget(null); }}
        title={`Delete "${deleteTarget?.label ?? ""}"?`}
        description="This permanently removes the field definition. Existing employee values stop showing. You can not undo this action — deactivate instead to hide the field temporarily."
        confirmLabel="Delete"
        destructive
        onConfirm={async () => { if (deleteTarget) await remove.mutateAsync(deleteTarget.id); }}
      />
    </div>
  );
}

function SwitchRow({
  id, title, description, checked, onCheckedChange,
}: {
  id: string;
  title: string;
  description: string;
  checked: boolean;
  onCheckedChange: (value: boolean) => void;
}) {
  return (
    <div className="flex items-center justify-between rounded-lg border p-3">
      <div>
        <Label htmlFor={id} className="text-sm font-medium">{title}</Label>
        <p className="text-xs text-muted-foreground">{description}</p>
      </div>
      <Switch id={id} checked={checked} onCheckedChange={onCheckedChange} aria-label={title} />
    </div>
  );
}

function CustomFieldDefDialog({
  open, onOpenChange, initial,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  initial: CustomFieldDefDTO | null;
}) {
  const qc = useQueryClient();
  const [fieldKey, setFieldKey] = useState("");
  const [label, setLabel] = useState("");
  const [fieldType, setFieldType] = useState<string>("TEXT");
  const [options, setOptions] = useState<string[]>([]);
  const [required, setRequired] = useState(false);
  const [sensitive, setSensitive] = useState(false);
  const [section, setSection] = useState("");
  const [sortOrder, setSortOrder] = useState("");
  const [active, setActive] = useState(true);
  const [syncKey, setSyncKey] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const fail = (key: string, message: string, controlId: string) => {
    setErrors((prev) => ({ ...prev, [key]: message }));
    document.getElementById(controlId)?.focus();
  };
  const clearError = (key: string) =>
    setErrors((prev) => {
      if (!prev[key]) return prev;
      const next = { ...prev };
      delete next[key];
      return next;
    });

  const nextKey = `${open}-${initial?.id ?? "new"}`;
  if (nextKey !== syncKey) {
    setSyncKey(nextKey);
    if (open) {
      setFieldKey(initial?.fieldKey ?? "");
      setLabel(initial?.label ?? "");
      setFieldType(initial?.fieldType ?? "TEXT");
      setOptions(initial?.options ? [...initial.options] : []);
      setRequired(initial?.required ?? false);
      setSensitive(initial?.sensitive ?? false);
      setSection(initial?.section ?? "");
      setSortOrder(initial?.sortOrder != null ? String(initial.sortOrder) : "");
      setActive(initial?.active ?? true);
      setErrors({});
    }
  }

  const mutation = useMutation({
    mutationFn: (payload: Record<string, unknown>) =>
      initial
        ? api.patch<CustomFieldDefDTO>(`${DEFS_URL}/${initial.id}`, payload)
        : api.post<CustomFieldDefDTO>(DEFS_URL, payload),
    onSuccess: () => {
      toast.success(initial ? "Custom field updated" : "Custom field created");
      void qc.invalidateQueries({ queryKey: CUSTOM_FIELD_DEFS_KEY });
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  function submit() {
    const trimmedLabel = label.trim();
    if (!trimmedLabel) { fail("label", "Label is required.", "cfd-label"); return; }
    if (trimmedLabel.length > 255) { fail("label", "Label must be at most 255 characters.", "cfd-label"); return; }
    const trimmedSection = section.trim();
    if (trimmedSection.length > 255) { fail("section", "Section must be at most 255 characters.", "cfd-section"); return; }

    let sortValue = 0;
    if (sortOrder.trim() !== "") {
      sortValue = Number(sortOrder);
      if (!Number.isInteger(sortValue) || sortValue < 0) {
        fail("sortOrder", "Sort order must be a whole number, 0 or more.", "cfd-sort");
        return;
      }
    }

    let cleanedOptions: string[] | null = null;
    if (fieldType === "SELECT") {
      cleanedOptions = options.map((o) => o.trim());
      if (cleanedOptions.length === 0 || cleanedOptions.some((o) => o === "")) {
        fail("options", "SELECT fields need at least one non-blank option.", "cfd-option-0");
        return;
      }
      if (cleanedOptions.some((o) => o.length > 255)) {
        fail("options", "Each option must be at most 255 characters.", "cfd-option-0");
        return;
      }
      if (new Set(cleanedOptions).size !== cleanedOptions.length) {
        fail("options", "Options must be unique.", "cfd-option-0");
        return;
      }
    }

    if (initial) {
      // PATCH: null = no change; identity fields (fieldKey/fieldType) are
      // immutable server-side, so they are omitted rather than echoed.
      // Section is the exception: always send the trimmed value — "" clears
      // the section server-side (null would leave it unchanged).
      mutation.mutate({
        label: trimmedLabel,
        section: trimmedSection,
        ...(cleanedOptions !== null ? { options: cleanedOptions } : {}),
        required,
        sensitive,
        sortOrder: sortValue,
        active,
      });
      return;
    }

    const key = fieldKey.trim();
    if (!key || key.length > 64 || !FIELD_KEY_RE.test(key)) {
      fail("fieldKey", "Field key must match ^[a-z][a-z0-9_]*$ (lowercase, max 64 characters).", "cfd-key");
      return;
    }
    mutation.mutate({
      fieldKey: key,
      label: trimmedLabel,
      fieldType,
      // Create: blank stores null server-side (no explicit section).
      section: trimmedSection === "" ? null : trimmedSection,
      options: cleanedOptions,
      required,
      sensitive,
      sortOrder: sortValue,
      active: true,
    });
  }

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      submitting={mutation.isPending}
      onSubmit={submit}
      title={initial ? `Edit ${initial.label}` : "Add custom field"}
      description="Extra employee fields shown on profiles. Sensitive fields are hidden unless the viewer has salary permission."
      submitLabel={initial ? "Save changes" : "Create field"}
      className="rounded-lg"
    >
      <div className="grid gap-3 sm:grid-cols-2">
        <Field
          label="Field key" required error={errors.fieldKey} controlId="cfd-key"
          hint={initial ? "Key can't be changed" : "Must match ^[a-z][a-z0-9_]*$"}
        >
          <Input
            id="cfd-key" aria-required maxLength={64} disabled={Boolean(initial)}
            value={fieldKey} onChange={(e) => { setFieldKey(e.target.value); clearError("fieldKey"); }}
            placeholder="e.g. blood_group" className="font-mono text-sm"
          />
        </Field>
        <Field label="Label" required error={errors.label} controlId="cfd-label">
          <Input
            id="cfd-label" aria-required maxLength={255}
            value={label} onChange={(e) => { setLabel(e.target.value); clearError("label"); }}
            placeholder="e.g. Blood group"
          />
        </Field>
        <Field
          label="Type" hint={initial ? "Type can't be changed" : undefined}
          labelMode="labelledBy" labelId="cfd-type-label" className="sm:col-span-2"
        >
          {(ids) => (
            <Select value={fieldType} disabled={Boolean(initial)} onValueChange={setFieldType}>
              <SelectTrigger id="cfd-type" aria-labelledby={ids.labelId} aria-describedby={initial ? ids.hintId : undefined} className="w-full">
                <SelectValue placeholder="Pick a type" />
              </SelectTrigger>
              <SelectContent>
                {FIELD_TYPE_OPTIONS.map((t) => <SelectItem key={t} value={t}>{statusLabel(t)}</SelectItem>)}
              </SelectContent>
            </Select>
          )}
        </Field>

        <Field
          label="Section"
          hint={initial ? "Groups this field on employee profiles; blank clears it back to Details" : "Groups this field on employee profiles; blank = Details"}
          error={errors.section}
          controlId="cfd-section"
          className="sm:col-span-2"
        >
          <Input
            id="cfd-section"
            maxLength={255}
            value={section} onChange={(e) => { setSection(e.target.value); clearError("section"); }}
            placeholder="e.g. Emergency contacts"
          />
        </Field>

        {fieldType === "SELECT" && (
          <div className="space-y-2 sm:col-span-2">
            <Label className="text-sm font-medium">Options</Label>
            <p className="text-xs text-muted-foreground">One option per row; employees pick exactly one.</p>
            {options.map((opt, i) => (
              <div key={i} className="flex items-center gap-2">
                <Input
                  id={`cfd-option-${i}`}
                  aria-label={`Option ${i + 1}`}
                  aria-describedby={errors.options ? "cfd-options-error" : undefined}
                  aria-invalid={errors.options ? true : undefined}
                  maxLength={255}
                  value={opt}
                  onChange={(e) => { setOptions((prev) => prev.map((o, j) => (j === i ? e.target.value : o))); clearError("options"); }}
                  placeholder={`Option ${i + 1}`}
                />
                <Button
                  type="button" variant="ghost" size="icon" aria-label={`Remove option ${i + 1}`}
                  onClick={() => setOptions((prev) => prev.filter((_, j) => j !== i))}
                >
                  <X className="h-4 w-4" />
                </Button>
              </div>
            ))}
            {errors.options && (
              <p id="cfd-options-error" className="text-xs font-medium text-destructive">{errors.options}</p>
            )}
            <Button type="button" variant="outline" size="sm" onClick={() => setOptions((prev) => [...prev, ""])}>
              <Plus className="mr-1.5 h-3.5 w-3.5" /> Add option
            </Button>
          </div>
        )}

        <Field label="Sort order" hint="Lower shows first (default 0)" error={errors.sortOrder} controlId="cfd-sort">
          <Input
            id="cfd-sort" type="number" min={0} step={1} inputMode="numeric"
            value={sortOrder} onChange={(e) => { setSortOrder(e.target.value); clearError("sortOrder"); }} placeholder="0"
          />
        </Field>
        <div className="grid content-end gap-3">
          <SwitchRow
            id="cfd-required" title="Required"
            description="Must be filled when custom fields are first saved for an employee."
            checked={required} onCheckedChange={setRequired}
          />
          <SwitchRow
            id="cfd-sensitive" title="Sensitive"
            description="Hidden (••••) unless the viewer has salary permission."
            checked={sensitive} onCheckedChange={setSensitive}
          />
          {initial && (
            <SwitchRow
              id="cfd-active" title="Active"
              description="Inactive fields disappear from employee profiles (values kept)."
              checked={active} onCheckedChange={setActive}
            />
          )}
        </div>
      </div>
    </FormDialog>
  );
}
