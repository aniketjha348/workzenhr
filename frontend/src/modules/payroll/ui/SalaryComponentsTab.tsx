"use client";

// Payroll — "Components" tab (payroll:read_all; mutations payroll:process).
// Customer-owned salary component catalogue backing salary template lines
// and FBP plan heads. Contract = backend `SalaryComponentController`:
//   GET    /api/v1/tenant/payroll/salary-components        -> bare array
//   POST   /api/v1/tenant/payroll/salary-components        {key,name,category,flags,defaultKind,sortOrder,gl*}
//   PATCH  /api/v1/tenant/payroll/salary-components/{id}   same fields, null = unchanged
//   DELETE /api/v1/tenant/payroll/salary-components/{id}   (soft delete)

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { SalaryComponentDTO } from "@/modules/payroll/types";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { FormDialog } from "@/components/shared/FormDialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { loadSalaryComponents } from "./fbp-helpers";

export const SALARY_COMPONENTS_QUERY_KEY = ["payroll", "salary-components"] as const;

const CATEGORY_OPTIONS = [
  { value: "EARNING", label: "Earning" },
  { value: "DEDUCTION", label: "Deduction" },
  { value: "EMPLOYER_CONTRIBUTION", label: "Employer contribution" },
  { value: "BENEFIT", label: "Benefit" },
  { value: "REIMBURSEMENT", label: "Reimbursement" },
  { value: "INFO", label: "Information" },
] as const;

const DEFAULT_KIND_OPTIONS = [
  { value: "FIXED", label: "Fixed amount (₹)" },
  { value: "PERCENT_OF_BASIC", label: "% of Basic" },
  { value: "PERCENT_OF_GROSS", label: "% of Gross" },
  { value: "PERCENT_OF_CTC", label: "% of CTC" },
] as const;

function categoryLabel(category: string | null | undefined): string {
  return CATEGORY_OPTIONS.find((o) => o.value === category)?.label ?? category ?? "—";
}

function kindLabel(kind: string | null | undefined): string {
  return DEFAULT_KIND_OPTIONS.find((o) => o.value === kind)?.label ?? kind ?? "—";
}

function wageFlags(c: SalaryComponentDTO): string[] {
  const flags: string[] = [];
  if (c.isTaxable) flags.push("Taxable");
  if (c.inPfWage) flags.push("PF");
  if (c.inEsiWage) flags.push("ESI");
  if (c.inBonusWage) flags.push("Bonus");
  return flags;
}

interface ComponentForm {
  key: string;
  name: string;
  category: string;
  defaultKind: string;
  sortOrder: string;
  isTaxable: boolean;
  inPfWage: boolean;
  inEsiWage: boolean;
  inBonusWage: boolean;
  glExpenseAccount: string;
  glLiabilityAccount: string;
}

const EMPTY_FORM: ComponentForm = {
  key: "",
  name: "",
  category: "EARNING",
  defaultKind: "FIXED",
  sortOrder: "50",
  isTaxable: true,
  inPfWage: false,
  inEsiWage: true,
  inBonusWage: false,
  glExpenseAccount: "",
  glLiabilityAccount: "",
};

function toForm(c: SalaryComponentDTO): ComponentForm {
  return {
    key: c.key ?? "",
    name: c.name ?? "",
    category: c.category ?? "EARNING",
    defaultKind: c.defaultKind ?? "FIXED",
    sortOrder: String(c.sortOrder ?? 0),
    isTaxable: c.isTaxable === true,
    inPfWage: c.inPfWage === true,
    inEsiWage: c.inEsiWage === true,
    inBonusWage: c.inBonusWage === true,
    glExpenseAccount: c.glExpenseAccount ?? "",
    glLiabilityAccount: c.glLiabilityAccount ?? "",
  };
}

export function ComponentsTab() {
  const permissions = usePermissions();
  const canProcess = hasPerm(permissions, "payroll:process");
  const qc = useQueryClient();
  const [dialogOpen, setDialogOpen] = useState(false);
  const [editing, setEditing] = useState<SalaryComponentDTO | null>(null);
  const [deleting, setDeleting] = useState<SalaryComponentDTO | null>(null);

  const componentsQ = useQuery({
    queryKey: SALARY_COMPONENTS_QUERY_KEY,
    queryFn: loadSalaryComponents,
  });
  const components = useMemo(() => componentsQ.data ?? [], [componentsQ.data]);

  const handleRetry = useCallback(() => {
    void componentsQ.refetch();
  }, [componentsQ]);

  const invalidate = () => {
    qc.invalidateQueries({ queryKey: SALARY_COMPONENTS_QUERY_KEY });
    qc.invalidateQueries({ queryKey: ["payroll", "salary-templates"] });
  };

  const create = useMutation({
    mutationFn: (form: ComponentForm) =>
      api.post("/api/v1/tenant/payroll/salary-components", {
        key: form.key.trim().toUpperCase(),
        name: form.name.trim(),
        category: form.category,
        isTaxable: form.isTaxable,
        inPfWage: form.inPfWage,
        inEsiWage: form.inEsiWage,
        inBonusWage: form.inBonusWage,
        defaultKind: form.defaultKind,
        sortOrder: Number(form.sortOrder) || 0,
        glExpenseAccount: form.glExpenseAccount.trim(),
        glLiabilityAccount: form.glLiabilityAccount.trim(),
      }),
    onSuccess: () => {
      toast.success("Salary component created.");
      setDialogOpen(false);
      setEditing(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const update = useMutation({
    mutationFn: ({ id, form }: { id: string; form: ComponentForm }) =>
      api.patch(`/api/v1/tenant/payroll/salary-components/${id}`, {
        key: form.key.trim().toUpperCase(),
        name: form.name.trim(),
        category: form.category,
        isTaxable: form.isTaxable,
        inPfWage: form.inPfWage,
        inEsiWage: form.inEsiWage,
        inBonusWage: form.inBonusWage,
        defaultKind: form.defaultKind,
        sortOrder: Number(form.sortOrder) || 0,
        glExpenseAccount: form.glExpenseAccount.trim(),
        glLiabilityAccount: form.glLiabilityAccount.trim(),
      }),
    onSuccess: () => {
      toast.success("Salary component updated.");
      setDialogOpen(false);
      setEditing(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const remove = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/tenant/payroll/salary-components/${id}`),
    onSuccess: () => {
      toast.success("Salary component deleted.");
      setDeleting(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const columns = useMemo<Column<SalaryComponentDTO>[]>(() => {
    const cols: Column<SalaryComponentDTO>[] = [
      {
        key: "key",
        header: "Component",
        render: (c) => (
          <span className="block min-w-0">
            <span className="flex flex-wrap items-center gap-2">
              <code className="rounded bg-muted px-1.5 py-0.5 font-mono text-xs font-semibold text-foreground">
                {c.key}
              </code>
              {c.name && c.name !== c.key && <span className="text-muted-foreground">{c.name}</span>}
            </span>
          </span>
        ),
      },
      {
        key: "category",
        header: "Category",
        render: (c) => <Badge variant="outline">{categoryLabel(c.category)}</Badge>,
      },
      {
        key: "defaultKind",
        header: "Default kind",
        render: (c) => <span className="text-muted-foreground">{kindLabel(c.defaultKind)}</span>,
      },
      {
        key: "flags",
        header: "Wage flags",
        render: (c) => {
          const flags = wageFlags(c);
          return flags.length > 0 ? (
            <span className="inline-flex flex-wrap gap-1">
              {flags.map((flag) => (
                <Badge key={flag} variant="outline" className="text-2xs">
                  {flag}
                </Badge>
              ))}
            </span>
          ) : (
            <span className="text-muted-foreground">—</span>
          );
        },
      },
      {
        key: "sortOrder",
        header: "Order",
        render: (c) => <span className="tabular-nums text-muted-foreground">{c.sortOrder ?? 0}</span>,
      },
    ];
    if (canProcess) {
      cols.push({
        key: "actions",
        header: "",
        className: "w-40 text-right",
        render: (c) => (
          <span className="inline-flex gap-2">
            <Button
              variant="outline"
              size="sm"
              className="h-7"
              onClick={() => {
                setEditing(c);
                setDialogOpen(true);
              }}
            >
              Edit
            </Button>
            <Button
              variant="outline"
              size="sm"
              className="h-7 text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
              disabled={remove.isPending}
              onClick={() => setDeleting(c)}
            >
              Delete
            </Button>
          </span>
        ),
      });
    }
    return cols;
  }, [canProcess, remove.isPending]);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="max-w-2xl text-sm leading-relaxed text-muted-foreground">
          Components are the building blocks of every payslip line and FBP plan head. Four defaults
          (Basic, HRA, Other allowances, Variable pay) are created the first time a workspace opens
          its component list; add your own earnings, deductions or contribution heads and reference
          them in salary template formulas.
        </p>
        {canProcess && (
          <Button
            onClick={() => {
              setEditing(null);
              setDialogOpen(true);
            }}
          >
            <Plus className="mr-1.5 h-4 w-4" /> New component
          </Button>
        )}
      </div>

      <DataTable
        columns={columns}
        rows={components}
        loading={componentsQ.isLoading}
        error={componentsQ.error}
        onRetry={handleRetry}
        rowKey={(c) => c.id}
        compact
        emptyTitle="No salary components yet"
        emptyDescription={
          canProcess
            ? "Create your first component so salary template lines and FBP plans can use it."
            : "Salary components appear once payroll processing creates them."
        }
        emptyAction={
          canProcess ? (
            <Button
              size="sm"
              onClick={() => {
                setEditing(null);
                setDialogOpen(true);
              }}
            >
              <Plus className="mr-1.5 h-4 w-4" /> New component
            </Button>
          ) : undefined
        }
      />

      <ComponentDialog
        open={dialogOpen}
        onOpenChange={setDialogOpen}
        editing={editing}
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
        title="Delete this salary component?"
        description={
          deleting
            ? `Delete "${deleting.name || deleting.key}"? It will no longer be available for new template lines or FBP plans. This cannot be undone.`
            : ""
        }
        confirmLabel="Delete component"
        destructive
        onConfirm={async () => {
          if (deleting) await remove.mutateAsync(deleting.id);
        }}
      />
    </div>
  );
}

function ComponentDialog({
  open,
  onOpenChange,
  editing,
  loading,
  onSave,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  editing: SalaryComponentDTO | null;
  loading: boolean;
  onSave: (form: ComponentForm) => void;
}) {
  const [form, setForm] = useState<ComponentForm>(EMPTY_FORM);
  const [baseline, setBaseline] = useState("");
  const seedKey = open ? editing?.id ?? "new" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      const next = editing ? toForm(editing) : EMPTY_FORM;
      setForm(next);
      setBaseline(JSON.stringify(next));
    }
  }
  const dirty = baseline !== "" && JSON.stringify(form) !== baseline;

  const keyOk = /^[A-Z][A-Z0-9_]*$/.test(form.key.trim());
  const sortOk = form.sortOrder.trim() === "" || (/^\d+$/.test(form.sortOrder.trim()));
  const valid = keyOk && form.name.trim().length > 0 && sortOk;

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title={editing ? "Edit salary component" : "New salary component"}
      description="The key is how formulas and templates reference this component (for example HRA or CONVEYANCE)."
      maxWidth="lg"
      dirty={dirty}
      submitting={loading}
      footer={null}
      onSubmit={() => {
        if (valid) onSave(form);
      }}
    >
      <div className="grid gap-4 sm:grid-cols-2">
        <div className="space-y-1.5">
          <Label htmlFor="sc-key">Key</Label>
          <Input
            id="sc-key"
            value={form.key}
            onChange={(e) =>
              setForm({ ...form, key: e.target.value.toUpperCase().replace(/[^A-Z0-9_]/g, "_") })
            }
            placeholder="e.g. CONVEYANCE"
          />
          <p className="text-xs text-muted-foreground">
            Uppercase letters, digits and underscores; must start with a letter.
          </p>
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="sc-name">Name</Label>
          <Input
            id="sc-name"
            value={form.name}
            onChange={(e) => setForm({ ...form, name: e.target.value })}
            placeholder="e.g. Conveyance allowance"
          />
        </div>
        <div className="space-y-1.5">
          <Label id="sc-category-label">Category</Label>
          <Select value={form.category} onValueChange={(v) => setForm({ ...form, category: v })}>
            <SelectTrigger id="sc-category" aria-labelledby="sc-category-label" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {CATEGORY_OPTIONS.map((o) => (
                <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="space-y-1.5">
          <Label id="sc-kind-label">Default template kind</Label>
          <Select value={form.defaultKind} onValueChange={(v) => setForm({ ...form, defaultKind: v })}>
            <SelectTrigger id="sc-kind" aria-labelledby="sc-kind-label" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {DEFAULT_KIND_OPTIONS.map((o) => (
                <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>
              ))}
            </SelectContent>
          </Select>
          <p className="text-xs text-muted-foreground">
            Pre-selected when this component is added to a salary template line.
          </p>
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="sc-order">Sort order</Label>
          <Input
            id="sc-order"
            type="number"
            min={0}
            value={form.sortOrder}
            onChange={(e) => setForm({ ...form, sortOrder: e.target.value })}
          />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="sc-gl-expense">GL expense account (optional)</Label>
          <Input
            id="sc-gl-expense"
            value={form.glExpenseAccount}
            onChange={(e) => setForm({ ...form, glExpenseAccount: e.target.value })}
            placeholder="e.g. 6100-BASIC"
          />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="sc-gl-liability">GL liability account (optional)</Label>
          <Input
            id="sc-gl-liability"
            value={form.glLiabilityAccount}
            onChange={(e) => setForm({ ...form, glLiabilityAccount: e.target.value })}
            placeholder="e.g. 2110-PAYABLE"
          />
        </div>
      </div>

      <fieldset className="rounded-lg border bg-muted/20 p-3">
        <legend className="px-1 text-xs font-semibold uppercase tracking-wide text-muted-foreground">
          Wage treatment
        </legend>
        <div className="grid gap-2.5 sm:grid-cols-2">
          <label className="flex items-center gap-2 text-sm">
            <Checkbox
              checked={form.isTaxable}
              onCheckedChange={(v) => setForm({ ...form, isTaxable: v })}
            />
            <span>Taxable</span>
          </label>
          <label className="flex items-center gap-2 text-sm">
            <Checkbox
              checked={form.inPfWage}
              onCheckedChange={(v) => setForm({ ...form, inPfWage: v })}
            />
            <span>Part of PF wage</span>
          </label>
          <label className="flex items-center gap-2 text-sm">
            <Checkbox
              checked={form.inEsiWage}
              onCheckedChange={(v) => setForm({ ...form, inEsiWage: v })}
            />
            <span>Part of ESI wage</span>
          </label>
          <label className="flex items-center gap-2 text-sm">
            <Checkbox
              checked={form.inBonusWage}
              onCheckedChange={(v) => setForm({ ...form, inBonusWage: v })}
            />
            <span>Part of bonus wage</span>
          </label>
        </div>
      </fieldset>

      {!valid && (
        <p className="text-xs text-muted-foreground">
          {!keyOk
            ? "Enter a valid key (letters, digits and underscores, starting with a letter)."
            : !form.name.trim()
              ? "Enter a display name for this component."
              : "Sort order must be a whole number."}
        </p>
      )}

      <FormDialog.Footer>
        <FormDialog.Cancel />
        <FormDialog.Submit disabled={!valid}>
          {editing ? "Save changes" : "Create component"}
        </FormDialog.Submit>
      </FormDialog.Footer>
    </FormDialog>
  );
}
