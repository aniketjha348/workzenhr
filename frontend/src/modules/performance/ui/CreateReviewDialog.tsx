"use client";

// Performance — new-review dialog, split from PerformancePage.tsx.
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
export function CreateReviewDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (open: boolean) => void }) {
  const qc = useQueryClient();
  const [form, setForm] = useState({
    employeeId: "",
    reviewerId: "",
    cycleName: "",
    periodStart: "",
    periodEnd: "",
    dueDate: "",
  });

  const employeesQ = useQuery({
    queryKey: ["employees-lite", "options", "all"],
    queryFn: () => api.get<{ rows: EmployeeOptionDTO[] }>("/api/v1/tenant/employees/options?limit=200"),
    enabled: open,
  });
  const reviewersQ = useQuery({
    queryKey: ["employees-lite", "options"],
    queryFn: () => api.get<{ rows: EmployeeOptionDTO[] }>("/api/v1/tenant/employees/options?limit=200&status=ACTIVE"),
    enabled: open,
  });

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
  const employees = employeesQ.data?.rows ?? [];
  const reviewers = reviewersQ.data?.rows ?? [];

  return (
    // Guard: Esc/overlay/X/Cancel cannot close mid-mutation. The success
    // path calls onOpenChange(false) directly (bypasses this guard), which
    // unmounts via the parent conditional-mount.
    <Dialog
      open={open}
      onOpenChange={(o) => {
        if (!mutation.isPending) onOpenChange(o);
      }}
    >
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>New review</DialogTitle>
          <DialogDescription>Create a review for an employee in a cycle.</DialogDescription>
        </DialogHeader>
        <div className="grid gap-3 sm:grid-cols-2">
          <div className="space-y-1.5">
            <Label id="perf-create-employee-label">Employee</Label>
            <Select value={form.employeeId} onValueChange={(v) => setForm((f) => ({ ...f, employeeId: v }))}>
              <SelectTrigger id="perf-create-employee" aria-labelledby="perf-create-employee-label" className="w-full"><SelectValue placeholder="Select employee" /></SelectTrigger>
              <SelectContent>
                {employees.map((e) => (
                  <SelectItem key={e.id} value={e.id}>
                    {e.name} · {e.employeeCode}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1.5">
            <Label id="perf-create-reviewer-label">Reviewer (optional)</Label>
            <Select value={form.reviewerId || "none"} onValueChange={(v) => setForm((f) => ({ ...f, reviewerId: v === "none" ? "" : v }))}>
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
          </div>
          <div className="space-y-1.5 sm:col-span-2">
            <Label htmlFor="perf-create-cycle-name">Cycle name</Label>
            <Input id="perf-create-cycle-name" value={form.cycleName} onChange={(e) => setForm((f) => ({ ...f, cycleName: e.target.value }))} placeholder="e.g. H1 2027" />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="perf-create-period-start">Period start</Label>
            <Input id="perf-create-period-start" type="date" value={form.periodStart} onChange={(e) => setForm((f) => ({ ...f, periodStart: e.target.value }))} />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="perf-create-period-end">Period end</Label>
            <Input id="perf-create-period-end" type="date" value={form.periodEnd} onChange={(e) => setForm((f) => ({ ...f, periodEnd: e.target.value }))} />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="perf-create-due-date">Due date (optional)</Label>
            <Input id="perf-create-due-date" type="date" value={form.dueDate} onChange={(e) => setForm((f) => ({ ...f, dueDate: e.target.value }))} />
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" disabled={mutation.isPending} onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton loading={mutation.isPending} disabled={!valid} onClick={() => mutation.mutate()}>
            Create review
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
