"use client";

// Performance — new-goal dialog, split from PerformancePage.tsx.
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import type { GoalDTO } from "@/modules/performance/types";
import { useEmployeeOptions } from "@/modules/employees/ui/use-employee-options";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { ALIGNMENT_LEVELS, ALIGNMENT_LEVEL_LABELS, recentQuarters } from "./performance-constants";
export function CreateGoalDialog({
  open,
  onOpenChange,
  defaultQuarter,
  canAssign,
  parentOptions = [],
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  defaultQuarter: string;
  canAssign: boolean;
  parentOptions?: GoalDTO[];
}) {
  const qc = useQueryClient();
  const initialForm = {
    employeeId: "",
    title: "",
    description: "",
    metric: "",
    targetValue: "",
    unit: "",
    quarter: defaultQuarter,
    dueDate: "",
    parentGoalId: "",
    weight: "100",
    alignmentLevel: "INDIVIDUAL",
  };
  const [form, setForm] = useState(initialForm);
  // Dirty baseline for the discard guard: the blank form as mounted.
  const [baseline] = useState(() => JSON.stringify(initialForm));
  const dirty = JSON.stringify(form) !== baseline;

  const employeesQ = useEmployeeOptions({ enabled: open && canAssign });

  const mutation = useMutation({
    mutationFn: () =>
      api.post("/api/v1/tenant/performance/goals", {
        ...(canAssign && form.employeeId ? { employeeId: form.employeeId } : {}),
        title: form.title.trim(),
        ...(form.description.trim() ? { description: form.description.trim() } : {}),
        metric: form.metric.trim(),
        targetValue: Number(form.targetValue),
        ...(form.unit.trim() ? { unit: form.unit.trim() } : {}),
        quarter: form.quarter,
        ...(form.dueDate ? { dueDate: form.dueDate } : {}),
        ...(form.parentGoalId ? { parentGoalId: form.parentGoalId } : {}),
        weight: Number(form.weight),
        alignmentLevel: form.alignmentLevel,
      }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["performance-goals"] });
      await qc.invalidateQueries({ queryKey: ["performance-goals-tree"] });
      await qc.invalidateQueries({ queryKey: ["performance-overview"] });
      toast.success("Goal created.");
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const weightValue = Number(form.weight);
  const weightInvalid = form.weight.trim() !== "" && !(weightValue >= 1 && weightValue <= 100);
  const valid = form.title.trim().length >= 3 && form.metric.trim().length >= 1 && Number(form.targetValue) > 0
    && !weightInvalid && form.weight.trim() !== "";
  const titleInvalid = form.title.trim().length > 0 && form.title.trim().length < 3;
  const targetInvalid = form.targetValue.trim() !== "" && !(Number(form.targetValue) > 0);

  // Guard: FormDialog's submitting guard blocks close while the create
  // mutation is in flight; success closes directly and unmounts.
  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title="New goal"
      description="Set a measurable goal for the quarter."
      maxWidth="lg"
      dirty={dirty}
      submitting={mutation.isPending}
      footer={null}
      onSubmit={() => {
        if (valid) mutation.mutate();
      }}
    >
        <div className="grid gap-3 sm:grid-cols-2">
          {canAssign && (
            <div className="space-y-1.5 sm:col-span-2">
              <Label id="perf-goal-owner-label">Owner</Label>
              <Select value={form.employeeId || "self"} disabled={employeesQ.isLoading} onValueChange={(v) => setForm((f) => ({ ...f, employeeId: v === "self" ? "" : v }))}>
                <SelectTrigger id="perf-goal-owner" aria-labelledby="perf-goal-owner-label" className="w-full"><SelectValue /></SelectTrigger>
                <SelectContent>
                  <SelectItem value="self">Myself</SelectItem>
                  {(employeesQ.data ?? []).map((e) => (
                    <SelectItem key={e.id} value={e.id}>
                      {e.name} · {e.employeeCode}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
              {employeesQ.isLoading ? (
                <p className="text-xs text-muted-foreground">Loading employees…</p>
              ) : employeesQ.isError ? (
                <InlineErrorMessage message={employeesQ.error.message} error={employeesQ.error} onRetry={() => void employeesQ.refetch()} />
              ) : null}
            </div>
          )}
          <div className="space-y-1.5 sm:col-span-2">
            <Label htmlFor="perf-goal-title">Title</Label>
            <Input id="perf-goal-title" value={form.title} aria-invalid={titleInvalid || undefined} aria-describedby="perf-goal-title-hint" onChange={(e) => setForm((f) => ({ ...f, title: e.target.value }))} placeholder="e.g. Close Q1 hiring plan" />
            <p id="perf-goal-title-hint" className={titleInvalid ? "text-xs text-danger dark:text-danger" : "text-xs text-muted-foreground"}>Title needs at least 3 characters.</p>
          </div>
          <div className="space-y-1.5 sm:col-span-2">
            <Label htmlFor="perf-goal-description">Description (optional)</Label>
            <Textarea id="perf-goal-description" value={form.description} onChange={(e) => setForm((f) => ({ ...f, description: e.target.value }))} rows={2} />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="perf-goal-metric">Metric</Label>
            <Input id="perf-goal-metric" value={form.metric} aria-describedby="perf-goal-metric-hint" onChange={(e) => setForm((f) => ({ ...f, metric: e.target.value }))} placeholder="e.g. hires" />
            <p id="perf-goal-metric-hint" className="text-xs text-muted-foreground">A metric is required (e.g. hires).</p>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="perf-goal-target-value">Target value</Label>
            <Input id="perf-goal-target-value" type="number" min={0} step="any" value={form.targetValue} aria-invalid={targetInvalid || undefined} aria-describedby="perf-goal-target-value-hint" onChange={(e) => setForm((f) => ({ ...f, targetValue: e.target.value }))} placeholder="e.g. 12" />
            <p id="perf-goal-target-value-hint" className={targetInvalid ? "text-xs text-danger dark:text-danger" : "text-xs text-muted-foreground"}>Target value must be greater than 0.</p>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="perf-goal-unit">Unit (optional)</Label>
            <Input id="perf-goal-unit" value={form.unit} onChange={(e) => setForm((f) => ({ ...f, unit: e.target.value }))} placeholder="e.g. hires" />
          </div>
          <div className="space-y-1.5">
            <Label id="perf-goal-quarter-label">Quarter</Label>
            <Select value={form.quarter} onValueChange={(v) => setForm((f) => ({ ...f, quarter: v }))}>
              <SelectTrigger id="perf-goal-quarter" aria-labelledby="perf-goal-quarter-label" className="w-full"><SelectValue /></SelectTrigger>
              <SelectContent>
                {recentQuarters(6).map((q) => (
                  <SelectItem key={q} value={q}>{q}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1.5 sm:col-span-2">
            <Label htmlFor="perf-goal-due-date">Due date (optional)</Label>
            <Input id="perf-goal-due-date" type="date" value={form.dueDate} onChange={(e) => setForm((f) => ({ ...f, dueDate: e.target.value }))} />
          </div>
          <div className="space-y-1.5 sm:col-span-2">
            <Label id="perf-goal-parent-label">Aligns to (optional)</Label>
            <Select value={form.parentGoalId || "none"} onValueChange={(v) => setForm((f) => ({ ...f, parentGoalId: v === "none" ? "" : v }))}>
              <SelectTrigger aria-labelledby="perf-goal-parent-label"><SelectValue placeholder="No parent goal" /></SelectTrigger>
              <SelectContent>
                <SelectItem value="none">No parent goal (root)</SelectItem>
                {parentOptions.filter((g) => g.quarter === form.quarter).map((g) => (
                  <SelectItem key={g.id} value={g.id}>{g.title} · {g.employeeName ?? g.employeeId}</SelectItem>
                ))}
              </SelectContent>
            </Select>
            <p className="text-xs text-muted-foreground">Cascade company → department → individual. The parent must be in the same quarter.</p>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="perf-goal-weight">Weight (%)</Label>
            <Input id="perf-goal-weight" type="number" min={1} max={100} value={form.weight} aria-invalid={weightInvalid || undefined}
              aria-describedby="perf-goal-weight-hint" onChange={(e) => setForm((f) => ({ ...f, weight: e.target.value }))} />
            <p id="perf-goal-weight-hint" className={weightInvalid ? "text-xs text-danger dark:text-danger" : "text-xs text-muted-foreground"}>Weight must be between 1 and 100.</p>
          </div>
          <div className="space-y-1.5">
            <Label id="perf-goal-level-label">Alignment level</Label>
            <Select value={form.alignmentLevel} onValueChange={(v) => setForm((f) => ({ ...f, alignmentLevel: v }))}>
              <SelectTrigger aria-labelledby="perf-goal-level-label"><SelectValue /></SelectTrigger>
              <SelectContent>
                {ALIGNMENT_LEVELS.map((level) => (
                  <SelectItem key={level} value={level}>{ALIGNMENT_LEVEL_LABELS[level]}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        </div>
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={!valid}>Create goal</FormDialog.Submit>
        </FormDialog.Footer>
    </FormDialog>
  );
}
