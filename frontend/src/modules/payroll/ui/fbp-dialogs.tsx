"use client";

// FBP plan/allocation dialogs, split out of FbpTab.tsx (behavior unchanged).
import { useState } from "react";
import { Plus, Trash2 } from "lucide-react";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import type { EmployeeFbpAllocationDTO, FbpPlanDTO, SalaryComponentDTO } from "@/modules/payroll/types";
import { inr } from "@/shared/utils/format";
import { FormDialog } from "@/components/shared/FormDialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { blankHead, fbpAmountWarning, salaryComponentLabel } from "./fbp-helpers";
import type { AllocationForm, HeadForm, PlanForm } from "./fbp-helpers";

export function FbpPlanDialog({
  open,
  onOpenChange,
  editing,
  components,
  componentsLoading,
  loading,
  onSave,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  editing: FbpPlanDTO | null;
  components: SalaryComponentDTO[];
  componentsLoading: boolean;
  loading: boolean;
  onSave: (form: PlanForm) => void;
}) {
  const [form, setForm] = useState<PlanForm>({ name: "", description: "", heads: [blankHead()] });
  // Dirty baseline for the discard guard: the form as seeded on open.
  const [baseline, setBaseline] = useState(() => JSON.stringify(form));

  // Reset on open (guarded render-phase re-seed, PayGroupsTab pattern).
  const seedKey = open ? editing?.id ?? "new" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      const next: PlanForm = editing
        ? {
            name: editing.name,
            description: editing.description ?? "",
            heads:
              editing.components.length > 0
                ? editing.components.map((h) => ({
                    componentId: h.componentId,
                    monthlyLimit: h.monthlyLimit != null ? String(h.monthlyLimit) : "",
                    restrictOverride: h.restrictOverride === true,
                  }))
                : [blankHead()],
          }
        : { name: "", description: "", heads: [blankHead()] };
      setForm(next);
      setBaseline(JSON.stringify(next));
    }
  }
  const dirty = JSON.stringify(form) !== baseline;

  const takenIds = new Set(form.heads.map((h) => h.componentId).filter(Boolean));
  const headsValid = form.heads.every((h) => {
    if (!h.componentId) return false;
    if (h.monthlyLimit.trim() !== "") {
      const limit = Number(h.monthlyLimit);
      if (!Number.isFinite(limit) || limit < 0) return false;
      if (h.restrictOverride && !(limit > 0)) return false;
    } else if (h.restrictOverride) {
      return false;
    }
    return true;
  });
  const valid = form.name.trim().length > 0 && headsValid && components.length > 0;

  const updateHead = (index: number, patch: Partial<HeadForm>) =>
    setForm((prev) => ({
      ...prev,
      heads: prev.heads.map((h, i) => (i === index ? { ...h, ...patch } : h)),
    }));

  const updateLimit = (index: number, value: string) =>
    setForm((prev) => ({
      ...prev,
      heads: prev.heads.map((h, i) =>
        i === index
          ? {
              ...h,
              monthlyLimit: value,
              // Restrict-override needs a positive limit to be meaningful.
              restrictOverride: Number(value) > 0 ? h.restrictOverride : false,
            }
          : h,
      ),
    }));

  const removeHead = (index: number) =>
    setForm((prev) => ({
      ...prev,
      heads: prev.heads.length <= 1 ? [blankHead()] : prev.heads.filter((_, i) => i !== index),
    }));

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title={editing ? "Edit FBP plan" : "New FBP plan"}
      description="Heads are the salary components employees can choose monthly amounts for. Leave a head's monthly limit blank for an uncapped head."
      maxWidth="2xl"
      dirty={dirty}
      submitting={loading}
      footer={null}
      onSubmit={() => {
        if (valid) onSave(form);
      }}
    >
      <div className="space-y-4">
        <div className="space-y-1.5">
          <Label htmlFor="fbp-plan-name">Name</Label>
          <Input
            id="fbp-plan-name"
            value={form.name}
            onChange={(e) => setForm({ ...form, name: e.target.value })}
            placeholder="e.g. Flexi benefits 2026-27"
          />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="fbp-plan-description">Description</Label>
          <Input
            id="fbp-plan-description"
            value={form.description}
            onChange={(e) => setForm({ ...form, description: e.target.value })}
            placeholder="Optional — what this plan covers"
          />
        </div>

        <div className="space-y-2">
          <div className="flex items-end justify-between gap-2">
            <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
              Benefit heads
            </p>
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="h-7"
              disabled={components.length === 0}
              onClick={() => setForm((prev) => ({ ...prev, heads: [...prev.heads, blankHead()] }))}
            >
              <Plus className="mr-1 h-3.5 w-3.5" /> Add head
            </Button>
          </div>
          {componentsLoading ? (
            <p className="text-sm text-muted-foreground">Loading salary components…</p>
          ) : components.length === 0 ? (
            <p className="text-sm text-muted-foreground">
              No salary components yet — create components before defining plan heads.
            </p>
          ) : (
            <>
              <div className="grid grid-cols-[1fr_9rem_8rem_2rem] items-end gap-2">
                <p className="text-xs text-muted-foreground">Component</p>
                <p className="text-xs text-muted-foreground">Monthly limit (₹)</p>
                <p className="text-xs text-muted-foreground">Restrict override</p>
                <span />
              </div>
              {form.heads.map((head, i) => {
                const canRestrict = Number(head.monthlyLimit) > 0;
                return (
                  <div key={i} className="grid grid-cols-[1fr_9rem_8rem_2rem] items-start gap-2">
                    <Select
                      value={head.componentId}
                      onValueChange={(v) => updateHead(i, { componentId: v })}
                    >
                      <SelectTrigger
                        className="w-full"
                        aria-label={`Head ${i + 1} component`}
                      >
                        <SelectValue placeholder="Pick a component" />
                      </SelectTrigger>
                      <SelectContent>
                        {components
                          .filter((c) => c.id === head.componentId || !takenIds.has(c.id))
                          .map((c) => (
                            <SelectItem key={c.id} value={c.id}>
                              {salaryComponentLabel(c)}
                            </SelectItem>
                          ))}
                      </SelectContent>
                    </Select>
                    <Input
                      type="number"
                      min={0}
                      value={head.monthlyLimit}
                      onChange={(e) => updateLimit(i, e.target.value)}
                      placeholder="Uncapped"
                      aria-label={`Head ${i + 1} monthly limit`}
                    />
                    <div className="pt-1">
                      <label className="flex items-center gap-1.5 text-xs font-medium">
                        <input
                          type="checkbox"
                          checked={head.restrictOverride}
                          disabled={!canRestrict}
                          onChange={(e) => updateHead(i, { restrictOverride: e.target.checked })}
                          aria-label={`Head ${i + 1} restrict override`}
                        />
                        All-or-nothing
                      </label>
                      {!canRestrict && (
                        <p className="mt-1 text-xs text-muted-foreground">
                          Needs a positive limit — then employees may choose only 0 or the full limit.
                        </p>
                      )}
                    </div>
                    <Button
                      type="button"
                      variant="ghost"
                      size="icon"
                      className="h-9 w-9 text-muted-foreground"
                      aria-label={`Remove head ${i + 1}`}
                      onClick={() => removeHead(i)}
                    >
                      <Trash2 className="h-4 w-4" />
                    </Button>
                  </div>
                );
              })}
            </>
          )}
        </div>
      </div>
      <FormDialog.Footer>
        <FormDialog.Cancel />
        <FormDialog.Submit disabled={!valid}>
          {editing ? "Save changes" : "Create plan"}
        </FormDialog.Submit>
      </FormDialog.Footer>
    </FormDialog>
  );
}

export function FbpAllocationDialog({
  open,
  onOpenChange,
  plan,
  employees,
  initial,
  defaultEmployeeId,
  defaultFinancialYear,
  componentLabelFor,
  loading,
  onSave,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  plan: FbpPlanDTO | null;
  employees: EmployeeOptionDTO[];
  initial: EmployeeFbpAllocationDTO | null;
  defaultEmployeeId: string;
  defaultFinancialYear: string;
  componentLabelFor: (a: EmployeeFbpAllocationDTO) => string;
  loading: boolean;
  onSave: (form: AllocationForm) => void;
}) {
  const [form, setForm] = useState<AllocationForm>({
    employeeId: "",
    componentId: "",
    amount: "",
    financialYear: defaultFinancialYear,
  });
  // Dirty baseline for the discard guard: the form as seeded on open.
  const [baseline, setBaseline] = useState(() => JSON.stringify(form));

  // Reset on open (guarded render-phase re-seed).
  const seedKey = open ? initial?.id ?? `new-${defaultEmployeeId}` : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      const next: AllocationForm = initial
        ? {
            employeeId: initial.employeeId,
            componentId: initial.componentId,
            amount: initial.monthlyAmount != null ? String(initial.monthlyAmount) : "",
            financialYear: initial.financialYear,
          }
        : {
            employeeId: defaultEmployeeId,
            componentId: "",
            amount: "",
            financialYear: defaultFinancialYear,
          };
      setForm(next);
      setBaseline(JSON.stringify(next));
    }
  }
  const dirty = JSON.stringify(form) !== baseline;

  const heads = plan?.components ?? [];
  const head = heads.find((h) => h.componentId === form.componentId) ?? null;
  const amount = Number(form.amount);
  const amountMissing = form.amount.trim() === "";
  const warning =
    head && !amountMissing
      ? fbpAmountWarning(
          head,
          amount,
          head.componentKey ?? form.componentId,
        )
      : null;

  const valid =
    !!form.employeeId &&
    !!form.componentId &&
    !!plan &&
    !amountMissing &&
    Number.isFinite(amount) &&
    amount >= 0 &&
    !warning &&
    form.financialYear.trim().length > 0;

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title={initial ? "Edit allocation" : "New allocation"}
      description={
        plan
          ? `One employee's monthly choice for a head of "${plan.name}".`
          : "Pick a plan and an employee first."
      }
      maxWidth="md"
      dirty={dirty}
      submitting={loading}
      footer={null}
      onSubmit={() => {
        if (valid) onSave(form);
      }}
    >
      <div className="space-y-4">
        <div className="space-y-1.5">
          <Label id="fbp-alloc-employee-label">Employee</Label>
          <Select
            value={form.employeeId}
            disabled={!!initial}
            onValueChange={(v) => setForm({ ...form, employeeId: v })}
          >
            <SelectTrigger id="fbp-alloc-employee" aria-labelledby="fbp-alloc-employee-label" className="w-full">
              <SelectValue placeholder="Pick an employee" />
            </SelectTrigger>
            <SelectContent>
              {employees.map((e) => (
                <SelectItem key={e.id} value={e.id}>
                  {e.name} ({e.employeeCode})
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="space-y-1.5">
          <Label id="fbp-alloc-component-label">Head (component)</Label>
          <Select
            value={form.componentId}
            disabled={!!initial}
            onValueChange={(v) => setForm({ ...form, componentId: v })}
          >
            <SelectTrigger id="fbp-alloc-component" aria-labelledby="fbp-alloc-component-label" className="w-full">
              <SelectValue placeholder="Pick a plan head" />
            </SelectTrigger>
            <SelectContent>
              {heads.map((h) => (
                <SelectItem key={h.id} value={h.componentId}>
                  {h.componentKey ?? h.componentId}
                  {h.monthlyLimit != null ? ` · max ${inr(h.monthlyLimit)}/mo` : " · uncapped"}
                  {h.restrictOverride === true ? " · all-or-nothing" : ""}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          {head?.monthlyLimit != null && (
            <p className="text-xs text-muted-foreground">
              Monthly limit {inr(head.monthlyLimit)}
              {head.restrictOverride === true
                ? " — restrict-override head: only 0 or the full limit is allowed."
                : "."}
            </p>
          )}
          {initial && (
            <p className="text-xs text-muted-foreground">
              Currently: {componentLabelFor(initial)} · {inr(initial.monthlyAmount)}/mo.
            </p>
          )}
        </div>
        <div className="grid grid-cols-2 gap-4">
          <div className="space-y-1.5">
            <Label htmlFor="fbp-alloc-amount">Monthly amount (₹)</Label>
            <Input
              id="fbp-alloc-amount"
              type="number"
              min={0}
              value={form.amount}
              onChange={(e) => setForm({ ...form, amount: e.target.value })}
              placeholder="0"
            />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="fbp-alloc-fy">Financial year</Label>
            <Input
              id="fbp-alloc-fy"
              value={form.financialYear}
              onChange={(e) => setForm({ ...form, financialYear: e.target.value })}
              placeholder="2026-27"
            />
          </div>
        </div>
        {warning && <p className="text-xs text-warning dark:text-warning">{warning}</p>}
      </div>
      <FormDialog.Footer>
        <FormDialog.Cancel />
        <FormDialog.Submit disabled={!valid}>Save allocation</FormDialog.Submit>
      </FormDialog.Footer>
    </FormDialog>
  );
}
