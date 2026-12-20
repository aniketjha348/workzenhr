"use client";

// Payroll — "Salary templates" tab (payroll:read_all; mutations
// payroll:process, enforced server-side — gating here is visual only).
// Contract = backend `SalaryTemplateController`:
//   GET    /api/v1/tenant/payroll/salary-templates        -> bare array
//   POST   /api/v1/tenant/payroll/salary-templates        {name,description,isDefault,effectiveFrom,components[]}
//   PATCH  /api/v1/tenant/payroll/salary-templates/{id}   same fields; components replaces lines wholesale
//   DELETE /api/v1/tenant/payroll/salary-templates/{id}   (soft delete)
//   GET    /api/v1/tenant/payroll/salary-components       -> bare array (line picker)
// Templates are LIVE compute inputs, not just presets: at pay-run time an
// employee's structure template (or the tenant default) defines the
// payslip breakdown, evaluated in line order (FIXED / PERCENT_OF_* /
// BALANCE_OF_CTC / FORMULA per backend `SalaryComponents`).

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus, Trash2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type {
  SalaryComponentDTO, SalaryTemplateDTO, TemplateComponentInput,
} from "@/modules/payroll/types";
import { fmtDate, inr, todayStr } from "@/shared/utils/format";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { MutButton } from "@/components/shared/MutButton";
import { FormDialog } from "@/components/shared/FormDialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { loadSalaryComponents, normalizeFbpList, salaryComponentLabel } from "./fbp-helpers";
import { validatePayrollFormula } from "./formula-syntax";

export const SALARY_TEMPLATES_QUERY_KEY = ["payroll", "salary-templates"] as const;
const EMPTY_TEMPLATES: SalaryTemplateDTO[] = [];
const EMPTY_COMPONENTS: SalaryComponentDTO[] = [];

const TEMPLATE_KINDS = [
  { value: "FIXED", label: "Fixed amount (₹)" },
  { value: "PERCENT_OF_BASIC", label: "% of Basic" },
  { value: "PERCENT_OF_GROSS", label: "% of Gross" },
  { value: "PERCENT_OF_CTC", label: "% of CTC" },
  { value: "BALANCE_OF_CTC", label: "Balance of CTC (remainder)" },
  { value: "FORMULA", label: "Formula" },
] as const;

const PERCENT_KINDS = new Set(["PERCENT_OF_BASIC", "PERCENT_OF_GROSS", "PERCENT_OF_CTC"]);

function kindLabel(kind: string | null | undefined): string {
  return TEMPLATE_KINDS.find((k) => k.value === kind)?.label ?? kind ?? "FIXED";
}

interface LineForm { componentId: string; kind: string; value: string; formula: string }
interface TemplateForm {
  name: string; description: string; isDefault: boolean; effectiveFrom: string; lines: LineForm[];
}

const blankLine = (): LineForm => ({ componentId: "", kind: "FIXED", value: "", formula: "" });

function lineValueText(kind: string | null, value: number | null, formula: string | null): string {
  if (kind === "FORMULA") return formula ?? "";
  if (kind === "BALANCE_OF_CTC") return "remainder";
  if (value == null) return "";
  return PERCENT_KINDS.has(kind ?? "") ? `${value}%` : inr(value);
}

function toTemplateInputs(lines: LineForm[]): TemplateComponentInput[] {
  return lines
    .filter((l) => l.componentId)
    .map((l, i) => ({
      componentId: l.componentId,
      kind: l.kind,
      value: l.kind === "BALANCE_OF_CTC" || l.kind === "FORMULA" ? null : Number(l.value),
      formula: l.kind === "FORMULA" ? l.formula.trim() || null : null,
      sortOrder: i + 1,
    }));
}

export function TemplatesTab() {
  const permissions = usePermissions();
  const canProcess = hasPerm(permissions, "payroll:process");
  const qc = useQueryClient();
  const [dialogOpen, setDialogOpen] = useState(false);
  const [editing, setEditing] = useState<SalaryTemplateDTO | null>(null);
  const [deleting, setDeleting] = useState<SalaryTemplateDTO | null>(null);

  const templatesQ = useQuery({
    queryKey: SALARY_TEMPLATES_QUERY_KEY,
    queryFn: async () =>
      normalizeFbpList<SalaryTemplateDTO>(
        await api.get<unknown>("/api/v1/tenant/payroll/salary-templates"),
      ),
  });
  const templates = useMemo(() => templatesQ.data ?? EMPTY_TEMPLATES, [templatesQ.data]);

  const componentsQ = useQuery({
    queryKey: ["payroll", "salary-components"],
    queryFn: loadSalaryComponents,
    staleTime: 5 * 60_000,
  });
  const components = useMemo(() => componentsQ.data ?? EMPTY_COMPONENTS, [componentsQ.data]);
  const componentById = useMemo(() => {
    const map = new Map<string, SalaryComponentDTO>();
    for (const c of components) map.set(c.id, c);
    return map;
  }, [components]);

  const invalidate = () => qc.invalidateQueries({ queryKey: SALARY_TEMPLATES_QUERY_KEY });

  const create = useMutation({
    mutationFn: (form: TemplateForm) =>
      api.post("/api/v1/tenant/payroll/salary-templates", {
        name: form.name.trim(),
        description: form.description.trim() || null,
        isDefault: form.isDefault,
        effectiveFrom: form.effectiveFrom || undefined,
        components: toTemplateInputs(form.lines),
      }),
    onSuccess: () => {
      toast.success("Salary template created.");
      setDialogOpen(false);
      setEditing(null);
      void invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const update = useMutation({
    mutationFn: ({ id, form }: { id: string; form: TemplateForm }) =>
      api.patch(`/api/v1/tenant/payroll/salary-templates/${id}`, {
        name: form.name.trim(),
        description: form.description.trim() || null,
        isDefault: form.isDefault,
        effectiveFrom: form.effectiveFrom || undefined,
        components: toTemplateInputs(form.lines),
      }),
    onSuccess: () => {
      toast.success("Salary template updated.");
      setDialogOpen(false);
      setEditing(null);
      void invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const remove = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/tenant/payroll/salary-templates/${id}`),
    onSuccess: () => {
      toast.success("Salary template deleted.");
      void invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const handleRetry = useCallback(() => {
    void templatesQ.refetch();
  }, [templatesQ]);

  const columns = useMemo<Column<SalaryTemplateDTO>[]>(() => {
    const cols: Column<SalaryTemplateDTO>[] = [
      {
        key: "name",
        header: "Template",
        render: (t) => (
          <span className="block">
            <span className="flex items-center gap-2">
              <span className="font-medium">{t.name}</span>
              {t.isDefault === true && (
                <Badge variant="outline" className="bg-success-subtle text-success dark:bg-success-subtle dark:text-success">
                  Default
                </Badge>
              )}
            </span>
            {t.description && (
              <span className="block text-xs text-muted-foreground">{t.description}</span>
            )}
          </span>
        ),
      },
      {
        key: "lines",
        header: "Component lines",
        render: (t) =>
          t.components.length === 0 ? (
            <span className="text-muted-foreground">No lines — legacy 4-bucket payslip</span>
          ) : (
            <span className="flex flex-wrap gap-1">
              {t.components.map((l) => (
                <Badge key={l.id} variant="outline">
                  {componentById.get(l.componentId)?.key ?? l.componentId}
                  {` · ${kindLabel(l.kind)}`}
                  {lineValueText(l.kind, l.value, l.formula) ? ` ${lineValueText(l.kind, l.value, l.formula)}` : ""}
                </Badge>
              ))}
            </span>
          ),
      },
      {
        key: "effectiveFrom",
        header: "Effective from",
        render: (t) => <span className="text-muted-foreground">{t.effectiveFrom ? fmtDate(t.effectiveFrom) : "—"}</span>,
      },
    ];
    if (canProcess) {
      cols.push({
        key: "actions",
        header: "",
        className: "w-40 text-right",
        render: (t) => (
          <span className="inline-flex gap-2">
            <Button variant="outline" size="sm" className="h-7" onClick={() => { setEditing(t); setDialogOpen(true); }}>
              Edit
            </Button>
            <Button
              variant="outline"
              size="sm"
              className="h-7 text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
              disabled={remove.isPending}
              onClick={() => setDeleting(t)}
            >
              Delete
            </Button>
          </span>
        ),
      });
    }
    return cols;
  }, [canProcess, componentById, remove.isPending]);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="max-w-2xl text-sm text-muted-foreground">
          A template defines how&#8202;—&thinsp;in which order, with which amounts&#8202;—&thinsp;an
          employee&#39;s monthly salary breaks into components on the payslip. Assign one per employee
          from Structures, or mark one as the tenant default for everyone without their own.
          Lines evaluate top-to-bottom; &#8220;Balance of CTC&#8221; pays whatever of the CTC is left.
        </p>
        {canProcess && (
          <Button onClick={() => { setEditing(null); setDialogOpen(true); }}>
            <Plus className="mr-1.5 h-4 w-4" /> New template
          </Button>
        )}
      </div>

      <DataTable
        columns={columns}
        rows={templates}
        loading={templatesQ.isLoading}
        error={templatesQ.isError}
        onRetry={handleRetry}
        rowKey={(t) => t.id}
        compact
        emptyTitle="No salary templates yet"
        emptyDescription={
          canProcess
            ? "Create the first template — or leave payslips as the legacy Basic + HRA + Allowances + Variable breakdown."
            : "Salary templates appear once payroll processing creates them."
        }
        emptyAction={
          canProcess ? (
            <Button size="sm" onClick={() => { setEditing(null); setDialogOpen(true); }}>
              <Plus className="mr-1.5 h-4 w-4" /> New template
            </Button>
          ) : undefined
        }
      />

      <TemplateDialog
        open={dialogOpen}
        onOpenChange={setDialogOpen}
        editing={editing}
        components={components}
        componentsLoading={componentsQ.isLoading}
        loading={create.isPending || update.isPending}
        onSave={(form) =>
          editing ? update.mutate({ id: editing.id, form }) : create.mutate(form)
        }
      />

      <ConfirmDialog
        open={deleting !== null}
        onOpenChange={(open) => {
          if (!open) setDeleting(null);
        }}
        title="Delete this salary template?"
        description={
          deleting
            ? `Delete "${deleting.name}"? Employees linked to it fall back to the tenant default (or the legacy breakdown). This cannot be undone.`
            : ""
        }
        confirmLabel="Delete template"
        destructive
        onConfirm={() => {
          if (deleting) remove.mutate(deleting.id);
        }}
      />
    </div>
  );
}

function TemplateDialog({
  open, onOpenChange, editing, components, componentsLoading, loading, onSave,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  editing: SalaryTemplateDTO | null;
  components: SalaryComponentDTO[];
  componentsLoading: boolean;
  loading: boolean;
  onSave: (form: TemplateForm) => void;
}) {
  const [form, setForm] = useState<TemplateForm>({
    name: "", description: "", isDefault: false, effectiveFrom: todayStr(), lines: [blankLine()],
  });

  // Dirty baseline for the discard guard: the form as seeded on open.
  const [baseline, setBaseline] = useState("");

  // Reset on open (guarded render-phase re-seed, FBP plan dialog pattern).
  const seedKey = open ? editing?.id ?? "new" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      const next: TemplateForm = editing
          ? {
              name: editing.name,
              description: editing.description ?? "",
              isDefault: editing.isDefault === true,
              effectiveFrom: editing.effectiveFrom ?? todayStr(),
              lines:
                editing.components.length > 0
                  ? editing.components.map((l) => ({
                      componentId: l.componentId,
                      kind: l.kind ?? "FIXED",
                      value: l.value != null ? String(l.value) : "",
                      formula: l.formula ?? "",
                    }))
                  : [blankLine()],
            }
          : { name: "", description: "", isDefault: false, effectiveFrom: todayStr(), lines: [blankLine()] };
      setForm(next);
      setBaseline(JSON.stringify(next));
    }
  }

  const dirty = baseline !== "" && JSON.stringify(form) !== baseline;

  const takenIds = new Set(form.lines.map((l) => l.componentId).filter(Boolean));
  const balanceOfCtcCount = form.lines.filter((l) => l.kind === "BALANCE_OF_CTC").length;
  const componentKeyById = new Map<string, string>();
  for (const component of components) {
    if (component.id && component.key) {
      componentKeyById.set(component.id, component.key.trim().toUpperCase());
    }
  }
  const seenComponentKeys: string[] = [];
  const formulaErrors: Array<string | null> = [];
  let formulasOk = true;
  for (const line of form.lines) {
    if (line.kind === "FORMULA") {
      const check = validatePayrollFormula(line.formula, seenComponentKeys);
      formulaErrors.push(check.ok ? null : check.error);
      if (!check.ok) formulasOk = false;
    } else {
      formulaErrors.push(null);
    }
    const key = line.componentId ? componentKeyById.get(line.componentId) : undefined;
    if (key) seenComponentKeys.push(key);
  }
  const linesValid =
    form.lines.length > 0 &&
    balanceOfCtcCount <= 1 &&
    formulasOk &&
    form.lines.every((l) => {
      if (!l.componentId) return false;
      if (l.kind === "FORMULA") return l.formula.trim().length > 0;
      if (l.kind === "BALANCE_OF_CTC") return true;
      if (l.value.trim() === "") return false;
      const v = Number(l.value);
      if (!Number.isFinite(v) || v < 0) return false;
      if (PERCENT_KINDS.has(l.kind) && v > 100) return false;
      return true;
    });
  const valid =
    form.name.trim().length > 0 &&
    /^\d{4}-\d{2}-\d{2}$/.test(form.effectiveFrom) &&
    linesValid &&
    components.length > 0;

  const updateLine = (index: number, patch: Partial<LineForm>) =>
    setForm((prev) => ({
      ...prev,
      lines: prev.lines.map((l, i) => (i === index ? { ...l, ...patch } : l)),
    }));

  const removeLine = (index: number) =>
    setForm((prev) => ({
      ...prev,
      lines: prev.lines.length <= 1 ? [blankLine()] : prev.lines.filter((_, i) => i !== index),
    }));

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title={editing ? "Edit salary template" : "New salary template"}
      description="Lines are evaluated in order at pay-run time against the employee's structure (Basic, gross and CTC bases). A formula line may use BASIC, GROSS, CTC, RUNNING, MIN/MAX/IF, and earlier lines by component key (e.g. HRA_BASIC)."
      maxWidth="2xl"
      dirty={dirty}
      submitting={loading}
      footer={null}
      onSubmit={() => {
        if (valid) onSave(form);
      }}
    >
        <div className="space-y-4">
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-1.5">
              <Label htmlFor="tpl-name">Name</Label>
              <Input
                id="tpl-name"
                value={form.name}
                onChange={(e) => setForm({ ...form, name: e.target.value })}
                placeholder="e.g. Standard 2026"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="tpl-effective">Effective from</Label>
              <Input
                id="tpl-effective"
                type="date"
                value={form.effectiveFrom}
                onChange={(e) => setForm({ ...form, effectiveFrom: e.target.value })}
              />
            </div>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="tpl-description">Description</Label>
            <Input
              id="tpl-description"
              value={form.description}
              onChange={(e) => setForm({ ...form, description: e.target.value })}
              placeholder="Optional — when this template applies"
            />
          </div>
          <div className="flex items-start gap-2.5">
            <Checkbox
              id="tpl-default"
              className="mt-0.5"
              checked={form.isDefault}
              onCheckedChange={(checked) => setForm({ ...form, isDefault: checked })}
            />
            <Label htmlFor="tpl-default" className="cursor-pointer text-sm font-medium">
              Tenant default
              <span className="block text-xs font-normal text-muted-foreground">
                Applies to employees whose structure has no template of its own. Only one
                default at a time — marking this one replaces the previous default.
              </span>
            </Label>
          </div>

          <div className="space-y-2">
            <div className="flex items-end justify-between gap-2">
              <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
                Component lines (evaluated in order)
              </p>
              <Button
                type="button"
                variant="outline"
                size="sm"
                className="h-7"
                disabled={components.length === 0}
                onClick={() => setForm((prev) => ({ ...prev, lines: [...prev.lines, blankLine()] }))}
              >
                <Plus className="mr-1 h-3.5 w-3.5" /> Add line
              </Button>
            </div>
            <p className="text-xs leading-relaxed text-muted-foreground">
              Formulas accept {" "}
              <code className="font-mono text-foreground">BASIC</code>,{" "}
              <code className="font-mono text-foreground">GROSS</code>,{" "}
              <code className="font-mono text-foreground">CTC</code>,{" "}
              <code className="font-mono text-foreground">RUNNING</code>,{" "}
              <code className="font-mono text-foreground">MIN(a, b)</code>,{" "}
              <code className="font-mono text-foreground">MAX(a, b)</code>,{" "}
              <code className="font-mono text-foreground">IF(cond, a, b)</code> and the keys of
              earlier lines (for example HRA). The formula is checked as you type and again when
              you save.
            </p>
            {componentsLoading ? (
              <p className="text-sm text-muted-foreground">Loading salary components…</p>
            ) : components.length === 0 ? (
              <p className="text-sm text-muted-foreground">
                No salary components yet — create components before defining template lines.
              </p>
            ) : (
              <>
                <div className="hidden grid-cols-[minmax(0,1fr)_10rem_9rem_2.25rem] items-end gap-2 sm:grid">
                  <p className="text-xs text-muted-foreground">Component</p>
                  <p className="text-xs text-muted-foreground">Kind</p>
                  <p className="text-xs text-muted-foreground">Value</p>
                  <span />
                </div>
                {form.lines.map((line, i) => (
                  <div
                    key={i}
                    className="space-y-1.5 rounded-lg border bg-card p-3 sm:rounded-none sm:border-0 sm:bg-transparent sm:p-0"
                  >
                    <div className="grid grid-cols-1 gap-2 sm:grid-cols-[minmax(0,1fr)_10rem_9rem_2.25rem] sm:items-start">
                    <Select
                      value={line.componentId}
                      onValueChange={(v) => {
                        const comp = components.find((c) => c.id === v);
                        updateLine(i, {
                          componentId: v,
                          kind: comp?.defaultKind && TEMPLATE_KINDS.some((k) => k.value === comp.defaultKind)
                            ? comp.defaultKind
                            : "FIXED",
                        });
                      }}
                    >
                      <SelectTrigger className="w-full" aria-label={`Line ${i + 1} component`}>
                        <SelectValue placeholder="Pick a component" />
                      </SelectTrigger>
                      <SelectContent>
                        {components
                          .filter((c) => c.id === line.componentId || !takenIds.has(c.id))
                          .map((c) => (
                            <SelectItem key={c.id} value={c.id}>
                              {salaryComponentLabel(c)}
                            </SelectItem>
                          ))}
                      </SelectContent>
                    </Select>
                    <Select value={line.kind} onValueChange={(v) => updateLine(i, { kind: v })}>
                      <SelectTrigger className="w-full" aria-label={`Line ${i + 1} kind`}>
                        <SelectValue />
                      </SelectTrigger>
                      <SelectContent>
                        {TEMPLATE_KINDS.map((k) => (
                          <SelectItem key={k.value} value={k.value}>{k.label}</SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                    {line.kind === "FORMULA" ? (
                      <Input
                        value={line.formula}
                        onChange={(e) => updateLine(i, { formula: e.target.value })}
                        placeholder="e.g. BASIC * 0.5 + HRA"
                        aria-label={`Line ${i + 1} formula`}
                        aria-invalid={formulaErrors[i] ? true : undefined}
                      />
                    ) : (
                      <Input
                        type="number"
                        min={0}
                        max={PERCENT_KINDS.has(line.kind) ? 100 : undefined}
                        step="any"
                        disabled={line.kind === "BALANCE_OF_CTC"}
                        value={line.value}
                        onChange={(e) => updateLine(i, { value: e.target.value })}
                        placeholder={
                          line.kind === "BALANCE_OF_CTC"
                            ? "Remainder"
                            : PERCENT_KINDS.has(line.kind)
                              ? "% (0–100)"
                              : "₹ / month"
                        }
                        aria-label={`Line ${i + 1} value`}
                      />
                    )}
                    <Button
                      type="button"
                      variant="ghost"
                      size="icon"
                      className="h-9 w-9 text-muted-foreground max-sm:justify-self-end"
                      aria-label={`Remove line ${i + 1}`}
                      onClick={() => removeLine(i)}
                    >
                      <Trash2 className="h-4 w-4" />
                    </Button>
                    </div>
                    {formulaErrors[i] && form.lines[i]?.formula.trim() ? (
                      <p role="alert" className="text-xs font-medium text-destructive">
                        {formulaErrors[i]}
                      </p>
                    ) : null}
                  </div>
                ))}
                {balanceOfCtcCount > 1 && (
                  <p role="alert" className="text-xs text-destructive">
                    Only one &ldquo;Balance of CTC&rdquo; line is allowed per template.
                  </p>
                )}
              </>
            )}
          </div>
        </div>
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={!valid}>
            {editing ? "Save changes" : "Create template"}
          </FormDialog.Submit>
        </FormDialog.Footer>
    </FormDialog>
  );
}
