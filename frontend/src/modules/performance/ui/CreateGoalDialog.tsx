"use client";

// Performance — new-goal dialog, split from PerformancePage.tsx.
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { recentQuarters } from "./performance-constants";
export function CreateGoalDialog({
  open,
  onOpenChange,
  defaultQuarter,
  canAssign,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  defaultQuarter: string;
  canAssign: boolean;
}) {
  const qc = useQueryClient();
  const [form, setForm] = useState({
    employeeId: "",
    title: "",
    description: "",
    metric: "",
    targetValue: "",
    unit: "",
    quarter: defaultQuarter,
    dueDate: "",
  });

  const employeesQ = useQuery({
    queryKey: ["employees-lite", "options", "all"],
    queryFn: () => api.get<{ rows: EmployeeOptionDTO[] }>("/api/v1/tenant/employees/options?limit=200"),
    enabled: open && canAssign,
  });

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
      }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["performance-goals"] });
      await qc.invalidateQueries({ queryKey: ["performance-overview"] });
      toast.success("Goal created.");
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const valid = form.title.trim().length >= 3 && form.metric.trim().length >= 1 && Number(form.targetValue) > 0;
  const titleInvalid = form.title.trim().length > 0 && form.title.trim().length < 3;
  const targetInvalid = form.targetValue.trim() !== "" && !(Number(form.targetValue) > 0);

  return (
    // Guard: see CreateReviewDialog — no close while the create mutation is
    // in flight; success closes directly and unmounts.
    <Dialog
      open={open}
      onOpenChange={(o) => {
        if (!mutation.isPending) onOpenChange(o);
      }}
    >
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>New goal</DialogTitle>
          <DialogDescription>Set a measurable goal for the quarter.</DialogDescription>
        </DialogHeader>
        <div className="grid gap-3 sm:grid-cols-2">
          {canAssign && (
            <div className="space-y-1.5 sm:col-span-2">
              <Label id="perf-goal-owner-label">Owner</Label>
              <Select value={form.employeeId || "self"} disabled={employeesQ.isLoading} onValueChange={(v) => setForm((f) => ({ ...f, employeeId: v === "self" ? "" : v }))}>
                <SelectTrigger id="perf-goal-owner" aria-labelledby="perf-goal-owner-label" className="w-full"><SelectValue /></SelectTrigger>
                <SelectContent>
                  <SelectItem value="self">Myself</SelectItem>
                  {(employeesQ.data?.rows ?? []).map((e) => (
                    <SelectItem key={e.id} value={e.id}>
                      {e.name} · {e.employeeCode}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
              {employeesQ.isLoading ? (
                <p className="text-xs text-muted-foreground">Loading employees…</p>
              ) : employeesQ.isError ? (
                <InlineErrorMessage message={employeesQ.error.message} onRetry={() => void employeesQ.refetch()} />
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
        </div>
        <DialogFooter>
          <Button variant="outline" disabled={mutation.isPending} onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton loading={mutation.isPending} disabled={!valid} onClick={() => mutation.mutate()}>
            Create goal
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
