"use client";

// WorkZen HR — Onboarding & Exit: per-employee onboarding task group.
// Split from LifecyclePage.tsx (behavior-preserving refactor).

import { Check, Circle, RotateCcw, Trash2 } from "lucide-react";
import type { HrTaskDTO } from "@/modules/lifecycle/types";
import type { HrTaskV14 } from "./lifecycle-v14-types";
import { fmtDate } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { CategoryChip } from "./CategoryChip";
import { DueDateText } from "./DueDateText";

export interface TaskGroup {
  employeeId: string;
  employeeName: string;
  employeeCode: string;
  tasks: HrTaskDTO[];
}

export function TaskGroupCard({
  group,
  onToggle,
  onDelete,
}: {
  group: TaskGroup;
  onToggle: (task: HrTaskDTO) => void;
  onDelete: (task: HrTaskDTO) => void;
}) {
  const done = group.tasks.filter((t) => t.status === "DONE").length;
  return (
    <div className="overflow-hidden rounded-lg border bg-card shadow-xs">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b bg-muted/30 px-4 py-3">
        <div className="flex items-center gap-2.5">
          <UserAvatar name={group.employeeName} className="h-8 w-8" />
          <div>
            <p className="text-sm font-medium leading-tight">
              {group.employeeName} <span className="font-normal text-muted-foreground">· {group.employeeCode}</span>
            </p>
            <p className="mt-0.5 text-xs text-muted-foreground">
              {done}/{group.tasks.length} task{group.tasks.length === 1 ? "" : "s"} done
            </p>
          </div>
        </div>
        <Badge variant="outline" className="font-medium">
          {done === group.tasks.length ? "All done" : `${group.tasks.length - done} open`}
        </Badge>
      </div>
      <ul className="divide-y">
        {group.tasks.map((t) => (
          <TaskRow key={t.id} task={t} onToggle={onToggle} onDelete={onDelete} />
        ))}
      </ul>
    </div>
  );
}

function TaskRow({
  task,
  onToggle,
  onDelete,
}: {
  task: HrTaskDTO;
  onToggle: (task: HrTaskDTO) => void;
  onDelete: (task: HrTaskDTO) => void;
}) {
  const done = task.status === "DONE";
  return (
    <li className="flex flex-col gap-3 px-4 py-3 sm:flex-row sm:items-center sm:justify-between">
      <div className="min-w-0">
        <div className="flex flex-wrap items-center gap-2">
          {done ? (
            <Check className="h-4 w-4 shrink-0 text-success dark:text-success" />
          ) : (
            <Circle className="h-4 w-4 shrink-0 text-muted-foreground" />
          )}
          <p className={cn("truncate text-sm font-medium", done && "text-muted-foreground line-through")}>
            {task.title}
          </p>
          <CategoryChip category={task.category} />
          <StatusBadge value={task.status} />
          {(task as HrTaskV14).mandatory && (
            <Badge
              variant="outline"
              className="border-warning/30 bg-warning-subtle font-medium text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning"
            >
              Mandatory
            </Badge>
          )}
          {(task as HrTaskV14).remindBeforeDays != null && (
            <Badge variant="outline" className="font-medium">
              Remind {(task as HrTaskV14).remindBeforeDays}d before
            </Badge>
          )}
          {(task as HrTaskV14).templateVersionNo != null && (
            <Badge variant="outline" className="font-medium">
              v{(task as HrTaskV14).templateVersionNo}
            </Badge>
          )}
          {(task as HrTaskV14).dependsOnTaskId && (
            <Badge variant="outline" className="font-medium" title="Completes only after its prerequisite task">
              After prerequisite
            </Badge>
          )}
        </div>
        {task.description && (
          <p className="mt-1 line-clamp-1 pl-6 text-xs text-muted-foreground">{task.description}</p>
        )}
        <p className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-1 pl-6 text-xs">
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
      <div className="flex shrink-0 items-center gap-1.5 pl-6 sm:pl-0">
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
    </li>
  );
}
