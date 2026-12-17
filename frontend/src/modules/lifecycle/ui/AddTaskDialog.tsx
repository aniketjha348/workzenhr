"use client";

// WorkZen HR — Onboarding & Exit: add-task dialog. Split from
// LifecyclePage.tsx (behavior-preserving refactor).

import { useState } from "react";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { TASK_CATEGORY_OPTIONS } from "./CategoryChip";
import { useEmployeeOptions } from "./use-employee-options";

export interface TaskForm {
  employeeId: string;
  title: string;
  category: string;
  dueDate: string;
  description: string;
}

export function AddTaskDialog({
  open,
  onOpenChange,
  loading,
  onSubmit,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  loading: boolean;
  onSubmit: (form: TaskForm) => void;
}) {
  const [form, setForm] = useState<TaskForm>({ employeeId: "", title: "", category: "HR", dueDate: "", description: "" });
  const employees = useEmployeeOptions("onboarding", open);

  // Re-seed whenever the dialog opens (guarded render-phase reset).
  const seedKey = open ? "new" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setForm({ employeeId: "", title: "", category: "HR", dueDate: "", description: "" });
    }
  }

  const valid = Boolean(form.employeeId) && form.title.trim().length > 0;

  return (
    <Dialog open={open} onOpenChange={(o) => !loading && onOpenChange(o)}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Add onboarding task</DialogTitle>
          <DialogDescription>An ad-hoc task on the onboarding checklist of an employee who has not exited.</DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="task-employee">Employee</Label>
            {employees.isError ? (
              <InlineErrorMessage message={employees.error.message} error={employees.error} onRetry={() => void employees.refetch()} />
            ) : (
              <Select value={form.employeeId} onValueChange={(v) => setForm({ ...form, employeeId: v })}>
                <SelectTrigger id="task-employee" className="w-full">
                  <SelectValue placeholder={employees.isLoading ? "Loading employees…" : "Pick an employee"} />
                </SelectTrigger>
                <SelectContent>
                  {(employees.data ?? []).length === 0 && !employees.isLoading && (
                    <div className="px-3 py-2 text-sm text-muted-foreground">No employees found.</div>
                  )}
                  {(employees.data ?? []).map((e) => (
                    <SelectItem key={e.id} value={e.id}>
                      {e.name ?? `${e.firstName} ${e.lastName}`} · {e.employeeCode}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            )}
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="task-title">Title</Label>
            <Input
              id="task-title"
              value={form.title}
              onChange={(e) => setForm({ ...form, title: e.target.value })}
              placeholder="e.g. Issue laptop and access badge"
            />
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="task-category">Category</Label>
              <Select value={form.category} onValueChange={(v) => setForm({ ...form, category: v })}>
                <SelectTrigger id="task-category" className="w-full">
                  <SelectValue placeholder="Pick a category" />
                </SelectTrigger>
                <SelectContent>
                  {TASK_CATEGORY_OPTIONS.map((c) => (
                    <SelectItem key={c.value} value={c.value}>
                      {c.label}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="task-due-date">Due date</Label>
              <Input
                id="task-due-date"
                type="date"
                value={form.dueDate}
                onChange={(e) => setForm({ ...form, dueDate: e.target.value })}
              />
            </div>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="task-notes">Notes (optional)</Label>
            <Textarea
              id="task-notes"
              rows={3}
              value={form.description}
              onChange={(e) => setForm({ ...form, description: e.target.value })}
              placeholder="Optional context for whoever completes this task"
            />
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <MutButton loading={loading} disabled={!valid} onClick={() => onSubmit(form)}>
            Add task
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
