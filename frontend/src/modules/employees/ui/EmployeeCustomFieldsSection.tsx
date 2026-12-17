"use client";

// Employee detail — custom fields (V24; V33 sections). Active definitions
// joined with this employee's values come from
// GET /employees/{id}/custom-fields in sortOrder order (the value DTO
// carries no sortOrder, so API order is authoritative). Values are grouped
// by def.section (null/blank/absent → "Details") preserving API order
// within each group and by first appearance across groups. Saves PUT only
// changed fields as {values:{fieldKey:raw}};
// null/blank clears server-side (required fields cannot be cleared, and
// the backend enforces required-on-first-save). Sensitive values arrive
// masked (value null, masked true) without employees:read_salary: they
// render read-only and are never included in a save payload.
import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Lock } from "lucide-react";
import { toast } from "sonner";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { Textarea } from "@/components/ui/textarea";
import { Field } from "@/components/shared/Field";
import { EmptyState } from "@/components/shared/EmptyState";
import { Skeleton } from "@/components/ui/skeleton";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { api } from "@/shared/middleware/client-api.client";
import type { CustomFieldValueDTO } from "@/modules/employees/types";
import { NONE } from "./employee-form-utils";
import { unwrapList } from "./employee-profile-types";
import { isRealDateString } from "./EmployeeProfileSectionDialogs";

export const customFieldsKey = (employeeId: string) =>
  ["tenant", "employee", employeeId, "custom-fields"] as const;

const customFieldsUrl = (employeeId: string) =>
  `/api/v1/tenant/employees/${employeeId}/custom-fields`;

const EMPTY_VALUE_ROWS: CustomFieldValueDTO[] = [];

/** Edited raw value: string for text-like/number/date/select, boolean for
 *  BOOLEAN, null = explicitly cleared (or BOOLEAN never set). */
type EditValue = string | boolean | null;

function initialEdit(row: CustomFieldValueDTO): EditValue {
  if (row.masked) return null;
  if (row.fieldType === "BOOLEAN") {
    return row.hasValue && typeof row.value === "boolean" ? row.value : null;
  }
  if (row.value === null || row.value === undefined) return "";
  return String(row.value);
}

/** Normalizes an edit (or the stored initial) to the PUT wire value. */
function payloadValue(row: CustomFieldValueDTO, raw: EditValue): string | number | boolean | null {
  if (row.fieldType === "BOOLEAN") {
    if (raw === null) return null;
    if (typeof raw === "boolean") return raw;
    return raw === "true";
  }
  if (raw === null) return null;
  const text = String(raw).trim();
  if (text === "") return null;
  if (row.fieldType === "NUMBER") return Number(text);
  return text;
}

export function EmployeeCustomFieldsSection({
  employeeId, canWrite,
}: {
  employeeId: string;
  canWrite: boolean;
}) {
  const qc = useQueryClient();
  const [edits, setEdits] = useState<Record<string, EditValue>>({});
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  const query = useQuery<CustomFieldValueDTO[]>({
    queryKey: customFieldsKey(employeeId),
    queryFn: async () =>
      unwrapList<CustomFieldValueDTO>(await api.get<unknown>(customFieldsUrl(employeeId))),
  });
  const rows = useMemo(() => query.data ?? EMPTY_VALUE_ROWS, [query.data]);

  // V33 sections: group by trimmed def.section (null/blank/absent →
  // "Details"), preserving backend order within groups and first-appearance
  // group order (Map insertion order). No client-side re-sorting.
  const groups = useMemo(() => {
    const byTitle = new Map<string, CustomFieldValueDTO[]>();
    for (const row of rows) {
      const title = row.section?.trim() ? row.section.trim() : "Details";
      const existing = byTitle.get(title);
      if (existing) existing.push(row);
      else byTitle.set(title, [row]);
    }
    return Array.from(byTitle, ([title, groupRows]) => ({ title, rows: groupRows }));
  }, [rows]);

  const currentEdit = (row: CustomFieldValueDTO): EditValue =>
    row.fieldKey in edits ? edits[row.fieldKey] : initialEdit(row);

  const changed = useMemo(() => {
    const out: { row: CustomFieldValueDTO; value: string | number | boolean | null }[] = [];
    for (const row of rows) {
      if (row.masked || !(row.fieldKey in edits)) continue;
      const next = payloadValue(row, edits[row.fieldKey]);
      const prev = payloadValue(row, initialEdit(row));
      if (JSON.stringify(next) !== JSON.stringify(prev)) out.push({ row, value: next });
    }
    return out;
  }, [rows, edits]);

  const save = useMutation({
    mutationFn: (values: Record<string, string | number | boolean | null>) =>
      api.put<CustomFieldValueDTO[]>(customFieldsUrl(employeeId), { values }),
    onSuccess: (data) => {
      toast.success("Custom fields saved");
      qc.setQueryData(customFieldsKey(employeeId), data);
      setEdits({});
    },
    onError: (err: Error) => toast.error(err.message),
  });

  function handleSave() {
    const values: Record<string, string | number | boolean | null> = {};
    for (const { row, value } of changed) {
      if (row.fieldType === "NUMBER" && value !== null && (typeof value !== "number" || !Number.isFinite(value))) {
        setFieldErrors((prev) => ({ ...prev, [row.fieldKey]: `"${row.label}" must be a number.` }));
        document.getElementById(`cf-${row.fieldKey}`)?.focus();
        return;
      }
      if (row.fieldType === "DATE" && typeof value === "string" && !isRealDateString(value)) {
        setFieldErrors((prev) => ({ ...prev, [row.fieldKey]: `"${row.label}" must be a real calendar date (YYYY-MM-DD).` }));
        document.getElementById(`cf-${row.fieldKey}`)?.focus();
        return;
      }
      values[row.fieldKey] = value;
    }
    if (Object.keys(values).length === 0) return;
    save.mutate(values);
  }

  const setEdit = (fieldKey: string, value: EditValue) => {
    setEdits((prev) => ({ ...prev, [fieldKey]: value }));
    setFieldErrors((prev) => {
      if (!prev[fieldKey]) return prev;
      const next = { ...prev };
      delete next[fieldKey];
      return next;
    });
  };

  const hasRequired = rows.some((r) => r.required);

  return (
    <section className="space-y-3">
      <div className="flex items-center justify-between gap-3">
        <p className="text-sm font-semibold">
          Custom fields <span className="font-normal text-muted-foreground">({rows.length})</span>
        </p>
        {canWrite && (
          <MutButton
            size="sm"
            loading={save.isPending}
            disabled={changed.length === 0}
            onClick={handleSave}
          >
            Save custom fields{changed.length > 0 ? ` (${changed.length})` : ""}
          </MutButton>
        )}
      </div>

      <Card className="shadow-xs">
        <CardContent className="p-5">
          {query.isPending ? (
            <div className="space-y-3 py-4" aria-busy="true">
              <Skeleton className="h-9 w-full" />
              <Skeleton className="h-9 w-full" />
              <Skeleton className="h-9 w-full" />
            </div>
          ) : query.isError ? (
            <InlineErrorMessage
              message={(query.error as Error).message || "Could not load custom fields."}
              error={query.error} onRetry={() => void query.refetch()}
            />
          ) : rows.length === 0 ? (
            <EmptyState
              title="No custom fields defined yet"
              description="HR can add fields in Organization → Custom fields."
              className="py-6"
            />
          ) : (
            <div className="space-y-4">
              <div className="space-y-5">
                {groups.map((group) => (
                  <div key={group.title} className="space-y-3">
                    <h3 className="text-sm font-semibold">{group.title}</h3>
                    <div className="grid gap-4 sm:grid-cols-2">
                      {group.rows.map((row) => (
                        <CustomFieldInput
                          key={row.fieldKey}
                          row={row}
                          value={currentEdit(row)}
                          disabled={!canWrite}
                          error={fieldErrors[row.fieldKey]}
                          onChange={(v) => setEdit(row.fieldKey, v)}
                        />
                      ))}
                    </div>
                  </div>
                ))}
              </div>
              <div className="flex flex-wrap items-center justify-between gap-2 border-t pt-3">
                <p className="text-xs text-muted-foreground">
                  {canWrite
                    ? "Only changed fields are sent. Blank clears a field"
                    : "Values are read-only for your role"}
                  {hasRequired ? "; required fields must be filled the first time custom fields are saved for this employee." : "."}
                </p>
                {canWrite && changed.length > 0 && (
                  <Button type="button" variant="ghost" size="sm" onClick={() => setEdits({})}>
                    Discard changes
                  </Button>
                )}
              </div>
            </div>
          )}
        </CardContent>
      </Card>
    </section>
  );
}

function CustomFieldInput({
  row, value, disabled, error, onChange,
}: {
  row: CustomFieldValueDTO;
  value: EditValue;
  disabled: boolean;
  error?: string;
  onChange: (value: EditValue) => void;
}) {
  const controlId = `cf-${row.fieldKey}`;
  const spanWide = row.fieldType === "TEXTAREA" ? "sm:col-span-2" : "";

  if (row.masked) {
    return (
      <Field label={row.label} required={row.required} controlId={controlId} className={spanWide}>
        <span
          id={controlId}
          className="flex h-9 items-center gap-1.5 text-sm text-muted-foreground"
        >
          <Lock className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
          •••• (hidden — salary permission required)
        </span>
      </Field>
    );
  }

  const clearable =
    !disabled && !row.required && payloadValue(row, value) !== null;
  const clearButton = clearable ? (
    <Button
      type="button"
      variant="ghost"
      size="sm"
      className="h-6 px-2 text-xs"
      onClick={() => onChange(null)}
    >
      Clear
    </Button>
  ) : null;

  const sensitiveHint = row.sensitive ? "Sensitive field" : undefined;

  if (row.fieldType === "BOOLEAN") {
    return (
      <div className={`flex items-center gap-2 ${spanWide}`}>
        <Field label={row.label} required={row.required} hint={sensitiveHint} error={error} className="min-w-0 flex-1" controlId={controlId}>
          <Switch
            id={controlId}
            checked={value === true}
            disabled={disabled}
            aria-label={row.label}
            onCheckedChange={(v) => onChange(v)}
          />
        </Field>
        <span className="text-sm text-muted-foreground">{value === true ? "Yes" : "No"}</span>
        {clearButton}
      </div>
    );
  }

  if (row.fieldType === "SELECT") {
    const options = row.options ?? [];
    const current = typeof value === "string" ? value : "";
    const orphan = current !== "" && !options.includes(current);
    return (
      <div className={`flex items-center gap-2 ${spanWide}`}>
        <Field label={row.label} required={row.required} hint={sensitiveHint} error={error} labelMode="labelledBy" labelId={`${controlId}-label`} className="min-w-0 flex-1">
          {(ids) => (
            <Select
              value={current === "" ? NONE : current}
              disabled={disabled}
              onValueChange={(v) => onChange(v === NONE ? "" : v)}
            >
              <SelectTrigger
                id={controlId}
                aria-labelledby={ids.labelId}
                aria-describedby={[error ? ids.errorId : null, sensitiveHint ? ids.hintId : null].filter(Boolean).join(" ") || undefined}
                aria-invalid={error ? true : undefined}
                className="w-full"
              >
                <SelectValue placeholder="Select…" />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={NONE}>Not set</SelectItem>
                {orphan && <SelectItem value={current}>{current}</SelectItem>}
                {options.map((o) => <SelectItem key={o} value={o}>{o}</SelectItem>)}
              </SelectContent>
            </Select>
          )}
        </Field>
        {clearButton}
      </div>
    );
  }

  if (row.fieldType === "TEXTAREA") {
    return (
      <div className={spanWide}>
        <Field label={row.label} required={row.required} hint={sensitiveHint} error={error} controlId={controlId}>
          <Textarea
            id={controlId}
            className="min-h-16"
            maxLength={2000}
            disabled={disabled}
            value={typeof value === "string" ? value : ""}
            onChange={(e) => onChange(e.target.value)}
          />
        </Field>
        {clearButton}
      </div>
    );
  }

  if (row.fieldType === "NUMBER") {
    return (
      <div className={`flex items-end gap-2 ${spanWide}`}>
        <Field label={row.label} required={row.required} hint={sensitiveHint} error={error} controlId={controlId} className="min-w-0 flex-1">
          <Input
            id={controlId}
            type="number"
            step="any"
            inputMode="decimal"
            disabled={disabled}
            value={value === null ? "" : String(value)}
            placeholder="e.g. 42.5"
            onChange={(e) => onChange(e.target.value)}
          />
        </Field>
        {clearButton}
      </div>
    );
  }

  if (row.fieldType === "DATE") {
    return (
      <div className={`flex items-end gap-2 ${spanWide}`}>
        <Field label={row.label} required={row.required} hint={sensitiveHint} error={error} controlId={controlId} className="min-w-0 flex-1">
          <Input
            id={controlId}
            type="date"
            disabled={disabled}
            value={typeof value === "string" ? value : ""}
            onChange={(e) => onChange(e.target.value)}
          />
        </Field>
        {clearButton}
      </div>
    );
  }

  // TEXT (and any unknown type): plain text input, max 255 chars server-side.
  return (
    <div className={`flex items-end gap-2 ${spanWide}`}>
      <Field label={row.label} required={row.required} hint={sensitiveHint} error={error} controlId={controlId} className="min-w-0 flex-1">
        <Input
          id={controlId}
          maxLength={255}
          disabled={disabled}
          value={typeof value === "string" ? value : ""}
          onChange={(e) => onChange(e.target.value)}
        />
      </Field>
      {clearButton}
      {row.sensitive && !disabled && <Badge variant="secondary" className="shrink-0 text-xs">Sensitive</Badge>}
    </div>
  );
}
