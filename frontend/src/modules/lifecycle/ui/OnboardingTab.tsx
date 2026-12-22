"use client";

// WorkZen HR — Onboarding & Exit: Onboarding tab. Split from
// LifecyclePage.tsx (behavior-preserving refactor); the page shell lives
// in LifecyclePage.tsx and the Probation tab in ProbationTab.tsx.

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { CheckCircle2, ClipboardList, Plus, TrendingUp } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { ListResponse } from "@/shared/types/common.types";
import type { HrTaskDTO } from "@/modules/lifecycle/types";
import type { HrTaskV14 } from "./lifecycle-v14-types";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { EmptyState } from "@/components/shared/EmptyState";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatCard } from "@/components/shared/StatCard";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { AddTaskDialog, type TaskForm } from "./AddTaskDialog";
import { TaskGroupCard, type TaskGroup, type TaskStatus } from "./TaskGroupCard";
import { useEmployeeOptions } from "./use-employee-options";

const TASKS_URL = "/api/v1/tenant/lifecycle/tasks";

const TASK_STATUS_OPTIONS = [
  { value: "PENDING", label: "Pending" },
  { value: "IN_PROGRESS", label: "In progress" },
  { value: "BLOCKED", label: "Blocked" },
  { value: "DONE", label: "Done" },
];

// ---------- Onboarding tab ----------

export function OnboardingTab() {
  const qc = useQueryClient();
  const [employee, setEmployee] = useState("ALL");
  const [status, setStatus] = useState("ALL");
  const [addOpen, setAddOpen] = useState(false);
  const [deleting, setDeleting] = useState<HrTaskDTO | null>(null);

  // Employees power both the filter dropdown and the add-task dialog.
  const employees = useEmployeeOptions("onboarding");

  // Exact open/done counts from the `total` of scoped queries (payloads of 1 row).
  const stats = useQuery({
    queryKey: ["lifecycle", "tasks", "onboarding-stats"],
    queryFn: async () => {
      const [all, done] = await Promise.all([
        api.get<ListResponse<HrTaskV14>>(`${TASKS_URL}?kind=ONBOARDING&pageSize=1`),
        api.get<ListResponse<HrTaskV14>>(`${TASKS_URL}?kind=ONBOARDING&status=DONE&pageSize=1`),
      ]);
      return { total: all.total, done: done.total };
    },
  });

  // Board with server-side employee/status filters (supported by listQuery).
  const boardParams = new URLSearchParams({ kind: "ONBOARDING", pageSize: "100" });
  if (employee !== "ALL") boardParams.set("employeeId", employee);
  if (status !== "ALL") boardParams.set("status", status);

  const board = useQuery({
    queryKey: ["lifecycle", "tasks", "board", { employee, status }],
    queryFn: () => api.get<ListResponse<HrTaskV14>>(`${TASKS_URL}?${boardParams.toString()}`),
  });
  const refetchStats = stats.refetch;
  const handleStatsRetry = useCallback(() => {
    void refetchStats();
  }, [refetchStats]);
  const refetchBoard = board.refetch;
  const handleBoardRetry = useCallback(() => {
    void refetchBoard();
  }, [refetchBoard]);
  const refetchEmployees = employees.refetch;
  const handleEmployeesRetry = useCallback(() => {
    void refetchEmployees();
  }, [refetchEmployees]);

  const createTask = useMutation({
    mutationFn: (form: TaskForm) =>
      api.post(TASKS_URL, {
        employeeId: form.employeeId,
        kind: "ONBOARDING",
        title: form.title.trim(),
        description: form.description.trim() || null,
        category: form.category,
        dueDate: form.dueDate || null,
      }),
    onSuccess: () => {
      toast.success("Task added.");
      setAddOpen(false);
      void qc.invalidateQueries({ queryKey: ["lifecycle"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  // Marking DONE stamps completedAt/completedBy; moving away from DONE clears them.
  const STATUS_TOAST: Record<TaskStatus, string> = {
    DONE: "Task marked done.",
    IN_PROGRESS: "Task marked in progress.",
    BLOCKED: "Task marked blocked.",
    PENDING: "Task reopened.",
  };
  const setTaskStatus = useMutation({
    mutationFn: ({ id, status }: { id: string; status: TaskStatus }) =>
      api.patch(`${TASKS_URL}/${id}`, { status }),
    onSuccess: (_d, vars) => {
      toast.success(STATUS_TOAST[vars.status]);
      void qc.invalidateQueries({ queryKey: ["lifecycle"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const setTaskDueDate = useMutation({
    mutationFn: ({ id, dueDate }: { id: string; dueDate: string | null }) =>
      api.patch(`${TASKS_URL}/${id}`, { dueDate }),
    onSuccess: () => {
      toast.success("Due date updated.");
      void qc.invalidateQueries({ queryKey: ["lifecycle"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const addInlineTask = useMutation({
    mutationFn: ({ employeeId, title }: { employeeId: string; title: string }) =>
      api.post(TASKS_URL, {
        employeeId,
        kind: "ONBOARDING",
        title: title.trim(),
        category: "HR",
      }),
    onSuccess: () => {
      toast.success("Task added.");
      void qc.invalidateQueries({ queryKey: ["lifecycle"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const removeTask = useMutation({
    mutationFn: (id: string) => api.del(`${TASKS_URL}/${id}`),
    onSuccess: () => {
      toast.success("Task deleted.");
      setDeleting(null);
      void qc.invalidateQueries({ queryKey: ["lifecycle"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const rows = board.data?.rows;
  const groups = useMemo(() => {
    const byEmployee = new Map<string, TaskGroup>();
    for (const t of rows ?? []) {
      let g = byEmployee.get(t.employeeId);
      if (!g) {
        g = { employeeId: t.employeeId, employeeName: t.employeeName, employeeCode: t.employeeCode, tasks: [] };
        byEmployee.set(t.employeeId, g);
      }
      g.tasks.push(t);
    }
    const list = [...byEmployee.values()];
    for (const g of list) {
      // Open tasks first, then by due date (undated last).
      g.tasks.sort((a, b) => {
        const aDone = a.status === "DONE";
        const bDone = b.status === "DONE";
        if (aDone !== bDone) return aDone ? 1 : -1;
        const ad = a.dueDate ?? "9999-12-31";
        const bd = b.dueDate ?? "9999-12-31";
        if (ad !== bd) return ad < bd ? -1 : 1;
        return a.createdAt < b.createdAt ? 1 : -1;
      });
    }
    return list;
  }, [rows]);

  const s = stats.data;
  const hasFilters = employee !== "ALL" || status !== "ALL";
  const employeeOptions = (employees.data ?? []).map((e) => ({
    value: e.id,
    label: `${e.name ?? `${e.firstName} ${e.lastName}`} · ${e.employeeCode}`,
  }));

  return (
    <div className="space-y-4">
      {stats.isError ? (
        <InlineErrorMessage message={stats.error.message} error={stats.error} onRetry={handleStatsRetry} />
      ) : !s ? (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {Array.from({ length: 3 }).map((_, i) => (
            <Card key={i} className="p-0 shadow-xs">
              <CardContent className="p-5">
                <Skeleton className="h-3 w-20" />
                <Skeleton className="mt-3 h-7 w-24" />
                <Skeleton className="mt-2 h-3 w-16" />
              </CardContent>
            </Card>
          ))}
        </div>
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          <StatCard label="Open tasks" value={s.total - s.done} icon={ClipboardList} iconClassName="text-primary-strong" />
          <StatCard
            label="Completed"
            value={s.done}
            icon={CheckCircle2}
            iconClassName="text-success dark:text-success"
          />
          <StatCard
            label="Completion"
            value={s.total > 0 ? `${Math.round((s.done / s.total) * 100)}%` : "—"}
            hint={`${s.done} of ${s.total} onboarding tasks done`}
            icon={TrendingUp}
            iconClassName="text-info dark:text-info"
          />
        </div>
      )}

      <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          <FilterSelect
            label="Employee"
            value={employee}
            onChange={setEmployee}
            options={employeeOptions}
            placeholder={employees.isLoading ? "Loading employees…" : "All employees"}
          />
          <FilterSelect
            label="Status"
            value={status}
            onChange={setStatus}
            options={TASK_STATUS_OPTIONS}
            placeholder="All statuses"
          />
        </div>
        <Button onClick={() => setAddOpen(true)}>
          <Plus className="mr-1.5 h-4 w-4" /> Add task
        </Button>
      </div>

      {employees.isError && (
        <InlineErrorMessage message={employees.error.message} error={employees.error} onRetry={handleEmployeesRetry} />
      )}

      {board.isError ? (
        <InlineErrorMessage message={board.error.message} error={board.error} onRetry={handleBoardRetry} />
      ) : board.isLoading ? (
        <div className="space-y-3">
          {Array.from({ length: 2 }).map((_, i) => (
            <div key={i} className="h-36 animate-pulse rounded-lg border bg-muted/30" />
          ))}
        </div>
      ) : groups.length === 0 ? (
        <EmptyState
          icon={ClipboardList}
          title={hasFilters ? "No tasks match these filters" : "No onboarding tasks yet"}
          description={
            hasFilters
              ? "Try clearing the employee or status filters."
              : "Add tasks manually here, or create ONBOARDING templates to generate checklists automatically when employees join."
          }
          action={
            !hasFilters && (
              <Button onClick={() => setAddOpen(true)}>
                <Plus className="mr-1.5 h-4 w-4" /> Add task
              </Button>
            )
          }
        />
      ) : (
        <div className="space-y-4">
          {groups.map((g) => (
            <TaskGroupCard
              key={g.employeeId}
              group={g}
              onToggle={(t) => setTaskStatus.mutate({ id: t.id, status: t.status === "DONE" ? "PENDING" : "DONE" })}
              onStatusChange={(t, status) => setTaskStatus.mutate({ id: t.id, status })}
              onDueDateChange={(t, dueDate) => setTaskDueDate.mutate({ id: t.id, dueDate })}
              onAdd={(title) => addInlineTask.mutateAsync({ employeeId: g.employeeId, title })}
              adding={addInlineTask.isPending && addInlineTask.variables?.employeeId === g.employeeId}
              onDelete={setDeleting}
            />
          ))}
        </div>
      )}

      <AddTaskDialog
        open={addOpen}
        onOpenChange={setAddOpen}
        loading={createTask.isPending}
        onSubmit={(form) => createTask.mutate(form)}
      />

      <ConfirmDialog
        open={Boolean(deleting)}
        onOpenChange={(o) => !o && setDeleting(null)}
        title={`Delete "${deleting?.title ?? ""}"?`}
        description="The task is removed from the onboarding checklist. This cannot be undone."
        confirmLabel="Delete task"
        destructive
        onConfirm={async () => {
          if (deleting) await removeTask.mutateAsync(deleting.id);
        }}
      />
    </div>
  );
}
