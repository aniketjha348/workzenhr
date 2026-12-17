"use client";

// WorkZen HR — Onboarding & Exit: per-employee onboarding task group.
// Split from LifecyclePage.tsx (behavior-preserving refactor).
//
// Upgraded with the Frappe HR checklist interaction model:
// - header shows "X of Y done" with a named progress bar
// - status menu per task (Pending / In progress / Blocked / Done)
// - one item open at a time; the details drawer animates
//   grid-template-rows 0fr -> 1fr and is inert while closed
// - due date editable inside the drawer
// - inline "Add task" row (Enter adds, Esc clears)
// - Mark done / Reopen + delete stay on the row for one-tap use

import { useId, useRef, useState } from "react";
import {
  Check,
  CheckCircle2,
  ChevronDown,
  Circle,
  CircleAlert,
  Clock,
  Plus,
  RotateCcw,
  Trash2,
} from "lucide-react";
import type { HrTaskDTO } from "@/modules/lifecycle/types";
import type { HrTaskV14 } from "./lifecycle-v14-types";
import { fmtDate } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Progress } from "@/components/ui/progress";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { CategoryChip } from "./CategoryChip";
import { DueDateText } from "./DueDateText";

export interface TaskGroup {
  employeeId: string;
  employeeName: string;
  employeeCode: string;
  tasks: HrTaskDTO[];
}

export type TaskStatus = "PENDING" | "IN_PROGRESS" | "BLOCKED" | "DONE";

const STATUS_OPTIONS: { value: TaskStatus; label: string }[] = [
  { value: "PENDING", label: "Pending" },
  { value: "IN_PROGRESS", label: "In progress" },
  { value: "BLOCKED", label: "Blocked" },
  { value: "DONE", label: "Done" },
];

function StatusMark({ status }: { status: string }) {
  if (status === "DONE") return <CheckCircle2 className="h-4 w-4 text-success dark:text-success" aria-hidden="true" />;
  if (status === "BLOCKED") return <CircleAlert className="h-4 w-4 text-danger dark:text-danger" aria-hidden="true" />;
  if (status === "IN_PROGRESS") return <Clock className="h-4 w-4 text-info dark:text-info" aria-hidden="true" />;
  return <Circle className="h-4 w-4 text-muted-foreground" aria-hidden="true" />;
}

export function TaskGroupCard({
  group,
  onToggle,
  onDelete,
  onStatusChange,
  onDueDateChange,
  onAdd,
  adding = false,
}: {
  group: TaskGroup;
  onToggle: (task: HrTaskDTO) => void;
  onDelete: (task: HrTaskDTO) => void;
  onStatusChange?: (task: HrTaskDTO, status: TaskStatus) => void;
  onDueDateChange?: (task: HrTaskDTO, dueDate: string | null) => void;
  onAdd?: (title: string) => Promise<unknown> | void;
  adding?: boolean;
}) {
  const [openId, setOpenId] = useState<string | null>(null);
  const done = group.tasks.filter((t) => t.status === "DONE").length;
  const blocked = group.tasks.filter((t) => t.status === "BLOCKED").length;
  const total = group.tasks.length;
  const pct = total > 0 ? Math.round((done / total) * 100) : 0;

  return (
    <div className="overflow-hidden rounded-lg border bg-card shadow-xs">
      <div className="border-b bg-muted/30 px-4 py-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2.5">
            <UserAvatar name={group.employeeName} className="h-8 w-8" />
            <div>
              <p className="text-sm font-medium leading-tight">
                {group.employeeName} <span className="font-normal text-muted-foreground">· {group.employeeCode}</span>
              </p>
              <p className="mt-0.5 text-xs text-muted-foreground">
                {done} of {total} done{blocked > 0 ? ` · ${blocked} blocked` : ""}
              </p>
            </div>
          </div>
          <Badge variant="outline" className="font-medium">
            {total > 0 && done === total ? "All done" : `${total - done} open`}
          </Badge>
        </div>
        <div className="mt-2.5 flex items-center gap-2">
          <Progress
            value={pct}
            aria-label={`${group.employeeName} checklist progress`}
            className="h-1.5 flex-1"
          />
          <span className="w-9 shrink-0 text-right text-xs tabular-nums text-muted-foreground">{pct}%</span>
        </div>
      </div>

      <ul className="divide-y">
        {group.tasks.map((t) => (
          <TaskRow
            key={t.id}
            task={t}
            open={openId === t.id}
            onToggleOpen={() => setOpenId((cur) => (cur === t.id ? null : t.id))}
            onToggle={onToggle}
            onDelete={onDelete}
            onStatusChange={onStatusChange}
            onDueDateChange={onDueDateChange}
          />
        ))}
        {onAdd && (
          <li className="px-4 py-2.5">
            <InlineAddTask employeeName={group.employeeName} onAdd={onAdd} adding={adding} />
          </li>
        )}
      </ul>
    </div>
  );
}

function TaskRow({
  task,
  open,
  onToggleOpen,
  onToggle,
  onDelete,
  onStatusChange,
  onDueDateChange,
}: {
  task: HrTaskDTO;
  open: boolean;
  onToggleOpen: () => void;
  onToggle: (task: HrTaskDTO) => void;
  onDelete: (task: HrTaskDTO) => void;
  onStatusChange?: (task: HrTaskDTO, status: TaskStatus) => void;
  onDueDateChange?: (task: HrTaskDTO, dueDate: string | null) => void;
}) {
  const done = task.status === "DONE";
  const v14 = task as HrTaskV14;

  return (
    <li className="px-4 py-3">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div className="flex min-w-0 flex-1 items-start gap-2.5">
          {onStatusChange ? (
            <DropdownMenu>
              <DropdownMenuTrigger asChild>
                <button
                  type="button"
                  aria-label={`Set status for ${task.title}`}
                  title="Set status"
                  className="mt-0.5 inline-flex h-6 w-6 shrink-0 items-center justify-center rounded-md outline-none transition-colors hover:bg-accent focus-visible:ring-2 focus-visible:ring-ring"
                >
                  <StatusMark status={task.status} />
                </button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="start">
                {STATUS_OPTIONS.map((option) => (
                  <DropdownMenuItem
                    key={option.value}
                    disabled={task.status === option.value}
                    onClick={() => onStatusChange(task, option.value)}
                  >
                    <StatusMark status={option.value} />
                    {option.label}
                    {task.status === option.value && (
                      <Check className="ml-auto h-3.5 w-3.5" aria-hidden="true" />
                    )}
                  </DropdownMenuItem>
                ))}
              </DropdownMenuContent>
            </DropdownMenu>
          ) : (
            <span className="mt-0.5 inline-flex h-6 w-6 shrink-0 items-center justify-center">
              <StatusMark status={task.status} />
            </span>
          )}

          <div className="min-w-0 flex-1">
            <button
              type="button"
              onClick={onToggleOpen}
              aria-expanded={open}
              className="group flex w-full flex-wrap items-center gap-2 rounded-md text-left outline-none focus-visible:ring-2 focus-visible:ring-ring"
            >
              <span
                className={cn(
                  "truncate text-sm font-medium group-hover:underline",
                  done && "text-muted-foreground line-through",
                )}
              >
                {task.title}
              </span>
              <CategoryChip category={task.category} />
              <StatusBadge value={task.status} />
              {v14.mandatory && (
                <Badge
                  variant="outline"
                  className="border-warning/30 bg-warning-subtle font-medium text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning"
                >
                  Mandatory
                </Badge>
              )}
              {v14.remindBeforeDays != null && (
                <Badge variant="outline" className="font-medium">
                  Remind {v14.remindBeforeDays}d before
                </Badge>
              )}
              {v14.templateVersionNo != null && (
                <Badge variant="outline" className="font-medium">
                  v{v14.templateVersionNo}
                </Badge>
              )}
              {v14.dependsOnTaskId && (
                <Badge variant="outline" className="font-medium" title="Completes only after its prerequisite task">
                  After prerequisite
                </Badge>
              )}
              <ChevronDown
                className={cn(
                  "ml-auto h-3.5 w-3.5 shrink-0 text-muted-foreground transition-transform",
                  open && "rotate-180",
                )}
                aria-hidden="true"
              />
            </button>

            {task.description && (
              <p className="mt-1 line-clamp-1 text-xs text-muted-foreground">{task.description}</p>
            )}
            <p className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-1 text-xs">
              <DueDateText date={task.dueDate} done={done} />
              {task.assigneeEmail && <span className="text-muted-foreground">· {task.assigneeEmail}</span>}
              {task.completedAt && (
                <span className="text-muted-foreground">
                  · completed {fmtDate(task.completedAt)}
                  {task.completedBy ? ` by ${task.completedBy}` : ""}
                </span>
              )}
            </p>
          </div>
        </div>

        <div className="flex shrink-0 items-center gap-1.5 pl-8 sm:pl-0">
          {done ? (
            <Button variant="outline" size="sm" onClick={() => onToggle(task)}>
              <RotateCcw className="mr-1 h-3.5 w-3.5" /> Reopen
            </Button>
          ) : (
            <Button variant="outline" size="sm" onClick={() => onToggle(task)}>
              <Check className="mr-1 h-3.5 w-3.5" /> Mark done
            </Button>
          )}
          <Button
            variant="ghost"
            size="icon"
            className="h-8 w-8 text-muted-foreground hover:text-danger dark:hover:text-danger"
            aria-label={`Delete ${task.title}`}
            onClick={() => onDelete(task)}
          >
            <Trash2 className="h-3.5 w-3.5" />
          </Button>
        </div>
      </div>

      {/* Details drawer — animates open with grid rows, inert while closed. */}
      <div
        className={cn(
          "grid transition-[grid-template-rows] duration-200 ease-out motion-reduce:transition-none",
          open ? "grid-rows-[1fr]" : "grid-rows-[0fr]",
        )}
        inert={!open}
      >
        <div className="min-h-0 overflow-hidden">
          <div className="mt-3 space-y-3 rounded-lg border bg-muted/30 p-3 sm:ml-8">
            {task.description ? (
              <p className="whitespace-pre-line text-xs text-muted-foreground">{task.description}</p>
            ) : (
              <p className="text-xs text-muted-foreground">No description.</p>
            )}
            <div className="grid gap-3 sm:grid-cols-2">
              {onDueDateChange && (
                <div className="space-y-1.5">
                  <Label htmlFor={`task-due-${task.id}`} className="text-xs">
                    Due date
                  </Label>
                  <Input
                    id={`task-due-${task.id}`}
                    type="date"
                    value={task.dueDate ?? ""}
                    onChange={(e) => onDueDateChange(task, e.target.value || null)}
                    className="h-9 bg-card"
                  />
                </div>
              )}
              <div className="space-y-1 text-xs text-muted-foreground">
                {task.assigneeEmail && (
                  <p>
                    Assigned to <span className="font-medium text-foreground">{task.assigneeEmail}</span>
                  </p>
                )}
                {task.completedAt && (
                  <p>
                    Completed {fmtDate(task.completedAt)}
                    {task.completedBy ? ` by ${task.completedBy}` : ""}
                  </p>
                )}
                {v14.remindBeforeDays != null && <p>Reminder {v14.remindBeforeDays}d before due date</p>}
                {v14.dependsOnTaskId && <p>Unlocks after its prerequisite task</p>}
                {!task.assigneeEmail && !task.completedAt && v14.remindBeforeDays == null && !v14.dependsOnTaskId && (
                  <p>No extra details for this task.</p>
                )}
              </div>
            </div>
          </div>
        </div>
      </div>
    </li>
  );
}

function InlineAddTask({
  employeeName,
  onAdd,
  adding,
}: {
  employeeName: string;
  onAdd: (title: string) => Promise<unknown> | void;
  adding: boolean;
}) {
  const [title, setTitle] = useState("");
  const inputRef = useRef<HTMLInputElement>(null);
  const inputId = useId();

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    const value = title.trim();
    if (!value || adding) return;
    try {
      await onAdd(value);
      setTitle("");
    } catch {
      // Keep the typed title so the add can be retried.
    }
  }

  return (
    <form onSubmit={submit} className="flex items-center gap-2">
      <label htmlFor={inputId} className="sr-only">
        Add task for {employeeName}
      </label>
      <Plus className="h-4 w-4 shrink-0 text-muted-foreground" aria-hidden="true" />
      <input
        id={inputId}
        ref={inputRef}
        value={title}
        onChange={(e) => setTitle(e.target.value)}
        onKeyDown={(e) => {
          if (e.key === "Escape") {
            setTitle("");
            e.currentTarget.blur();
          }
        }}
        placeholder="Add task and press Enter"
        disabled={adding}
        className="h-8 min-w-0 flex-1 bg-transparent text-sm outline-none placeholder:text-muted-foreground disabled:opacity-60"
      />
      {title.trim() && (
        <Button type="submit" size="sm" variant="outline" disabled={adding}>
          {adding ? "Adding…" : "Add"}
        </Button>
      )}
    </form>
  );
}
