"use client";

// Performance — new-review dialog, split from PerformancePage.tsx.
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import { useEmployeeOptions } from "@/modules/employees/ui/use-employee-options";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
export function CreateReviewDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (open: boolean) => void }) {
  const qc = useQueryClient();
  const initialForm = {
    employeeId: "",
    reviewerId: "",
    cycleName: "",
    periodStart: "",
    periodEnd: "",
    dueDate: "",
  };
  const [form, setForm] = useState(initialForm);
  // Dirty baseline for the discard guard: the blank form as mounted.
  const [baseline] = useState(() => JSON.stringify(initialForm));
  const dirty = JSON.stringify(form) !== baseline;

  const employeesQ = useEmployeeOptions({ enabled: open });
  const reviewersQ = useEmployeeOptions({ status: "ACTIVE", enabled: open });

  const mutation = useMutation({
    mutationFn: () =>
      api.post("/api/v1/tenant/performance/reviews", {
        employeeId: form.employeeId,
        ...(form.reviewerId ? { reviewerId: form.reviewerId } : {}),
        cycleName: form.cycleName.trim(),
        periodStart: form.periodStart,
        periodEnd: form.periodEnd,
        ...(form.dueDate ? { dueDate: form.dueDate } : {}),
      }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["performance-reviews"] });
      await qc.invalidateQueries({ queryKey: ["performance-overview"] });
      toast.success("Review created.");
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const valid =
    form.employeeId && form.cycleName.trim().length >= 2 && form.periodStart && form.periodEnd && form.periodStart <= form.periodEnd;
  const cycleInvalid = form.cycleName.trim().length > 0 && form.cycleName.trim().length < 2;
  const periodInvalid = Boolean(form.periodStart && form.periodEnd && form.periodStart > form.periodEnd);
  const employees = employeesQ.data ?? [];
  const reviewers = reviewersQ.data ?? [];

  // Guard: FormDialog's submitting guard blocks close mid-mutation. The
  // success path calls onOpenChange(false) directly (bypasses this guard),
  // which unmounts via the parent conditional-mount.
  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title="New review"
      description="Create a review for an employee in a cycle."
      maxWidth="lg"
      dirty={dirty}
      submitting={mutation.isPending}
      footer={null}
      onSubmit={() => {
        if (valid) mutation.mutate();
      }}
    >
        <div className="grid gap-3 sm:grid-cols-2">
          <div className="space-y-1.5">
            <Label id="perf-create-employee-label">Employee</Label>
            <Select value={form.employeeId} disabled={employeesQ.isLoading} onValueChange={(v) => setForm((f) => ({ ...f, employeeId: v }))}>
              <SelectTrigger id="perf-create-employee" aria-labelledby="perf-create-employee-label" className="w-full"><SelectValue placeholder="Select employee" /></SelectTrigger>
              <SelectContent>
                {employees.map((e) => (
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
            ) : employees.length === 0 ? (
              <p className="text-xs text-muted-foreground">No employees found.</p>
            ) : null}
          </div>
          <div className="space-y-1.5">
            <Label id="perf-create-reviewer-label">Reviewer (optional)</Label>
            <Select value={form.reviewerId || "none"} disabled={reviewersQ.isLoading} onValueChange={(v) => setForm((f) => ({ ...f, reviewerId: v === "none" ? "" : v }))}>
              <SelectTrigger id="perf-create-reviewer" aria-labelledby="perf-create-reviewer-label" className="w-full"><SelectValue placeholder="Assign later" /></SelectTrigger>
              <SelectContent>
                <SelectItem value="none">Assign later</SelectItem>
                {reviewers.map((e) => (
                  <SelectItem key={e.id} value={e.id}>
                    {e.name} · {e.employeeCode}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            {reviewersQ.isLoading ? (
              <p className="text-xs text-muted-foreground">Loading reviewers…</p>
            ) : reviewersQ.isError ? (
              <InlineErrorMessage message={reviewersQ.error.message} error={reviewersQ.error} onRetry={() => void reviewersQ.refetch()} />
            ) : null}
          </div>
          <div className="space-y-1.5 sm:col-span-2">
            <Label htmlFor="perf-create-cycle-name">Cycle name</Label>
            <Input id="perf-create-cycle-name" value={form.cycleName} aria-invalid={cycleInvalid || undefined} aria-describedby="perf-create-cycle-name-hint" onChange={(e) => setForm((f) => ({ ...f, cycleName: e.target.value }))} placeholder="e.g. H1 2027" />
            <p id="perf-create-cycle-name-hint" className={cycleInvalid ? "text-xs text-danger dark:text-danger" : "text-xs text-muted-foreground"}>Cycle name needs at least 2 characters.</p>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="perf-create-period-start">Period start</Label>
            <Input id="perf-create-period-start" type="date" value={form.periodStart} onChange={(e) => setForm((f) => ({ ...f, periodStart: e.target.value }))} />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="perf-create-period-end">Period end</Label>
            <Input id="perf-create-period-end" type="date" value={form.periodEnd} aria-invalid={periodInvalid || undefined} aria-describedby="perf-create-period-end-hint" onChange={(e) => setForm((f) => ({ ...f, periodEnd: e.target.value }))} />
            <p id="perf-create-period-end-hint" className={periodInvalid ? "text-xs text-danger dark:text-danger" : "text-xs text-muted-foreground"}>Period end must be on or after period start.</p>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="perf-create-due-date">Due date (optional)</Label>
            <Input id="perf-create-due-date" type="date" value={form.dueDate} onChange={(e) => setForm((f) => ({ ...f, dueDate: e.target.value }))} />
          </div>
        </div>
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={!valid}>Create review</FormDialog.Submit>
        </FormDialog.Footer>
    </FormDialog>
  );
}
