"use client";

// Attendance "Shifts" tab — weekly/monthly roster board (issue #109).
//
// Employees × days grid with the server-resolved effective shift per cell,
// holiday and weekly-off overlays. Reassignment is possible without a dialog
// per employee: drag a shift from the palette onto a cell (one-day override),
// or select employees and bulk-assign a shift for the visible window. Only
// EMPLOYEE-tier assignment rows can be removed from a cell; group rows stay in
// the assignment history where they belong.

import { useMemo, useState } from "react";
import { ChevronLeft, ChevronRight, GripVertical, X } from "lucide-react";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { hasPerm } from "@/shared/permissions/permissions";
import type { ShiftRow } from "@/modules/attendance/types";
import {
  useBulkCreateShiftAssignments,
  useCreateShiftAssignment,
  useDeleteShiftAssignment,
  useShiftRosterBoard,
} from "@/modules/attendance/services/att-queries";
import type { ShiftRosterBoardCell } from "@/modules/attendance/services/att-api";
import { addDays, MONTH_NAMES, monthDates } from "@/shared/utils/date-utils";
import { todayStr } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";
import { BulkActionBar } from "@/components/shared/BulkActionBar";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { EmptyState } from "@/components/shared/EmptyState";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Input } from "@/components/ui/input";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";

const WEEKDAY_SHORT = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];

/** Monday-first week start for a "YYYY-MM-DD" date. */
function weekStart(date: string): string {
  const d = new Date(`${date}T00:00:00`);
  const offset = (d.getDay() + 6) % 7;
  return addDays(date, -offset);
}

function monthBounds(date: string): { from: string; to: string } {
  const month = date.slice(0, 7);
  const dates = monthDates(month);
  return { from: dates[0], to: dates[dates.length - 1] };
}

function dayNumber(date: string): string {
  return date.slice(8, 10);
}

function shiftTone(shiftId: string | null): string {
  if (!shiftId) return "";
  let hash = 0;
  for (let i = 0; i < shiftId.length; i += 1) hash = (hash * 31 + shiftId.charCodeAt(i)) % 5;
  // Categorical chips resolve to the semantic tone ladder (like STATUS_TONES)
  // so they follow dark mode + tenant brand without per-hue dark: twins. The
  // 5th slot re-uses danger (rose): colour is a redundant cue here — the
  // shift name is always rendered beside the chip.
  return [
    "border-info/30 bg-info-subtle text-info",
    "border-success/30 bg-success-subtle text-success",
    "border-warning/30 bg-warning-subtle text-warning",
    "border-danger/25 bg-danger-subtle text-danger",
    "border-neutral/25 bg-neutral-subtle text-muted-foreground",
  ][hash];
}

function cellLabel(cell: ShiftRosterBoardCell): { primary: string; secondary: string | null } {
  if (cell.state === "HOLIDAY") {
    return { primary: cell.holidayName ?? "Holiday", secondary: "Holiday" };
  }
  if (cell.state === "WEEKLY_OFF") {
    return { primary: "Off", secondary: "Weekly off" };
  }
  if (cell.state === "SHIFT") {
    return { primary: cell.shiftName ?? "Shift", secondary: `${cell.startTime}–${cell.endTime}` };
  }
  return { primary: "—", secondary: "Unassigned" };
}

export function ShiftRosterBoard({ shifts }: { shifts: ShiftRow[] }) {
  const canManage = hasPerm(usePermissions(), "attendance:manage_shifts");
  const [anchor, setAnchor] = useState(todayStr());
  const [mode, setMode] = useState<"week" | "month">("week");
  const [search, setSearch] = useState("");
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [bulkShiftId, setBulkShiftId] = useState("");

  const bounds = mode === "week"
    ? { from: weekStart(anchor), to: addDays(weekStart(anchor), 6) }
    : monthBounds(anchor);

  const { data, isLoading, isError, error, refetch } = useShiftRosterBoard(bounds.from, bounds.to);

  const assignOne = useCreateShiftAssignment();
  const removeAssignment = useDeleteShiftAssignment();
  const bulkAssign = useBulkCreateShiftAssignments({
    onSuccess: () => {
      setSelected(new Set());
      setBulkShiftId("");
    },
  });

  const days = data?.days ?? [];
  const employees = useMemo(() => {
    const all = data?.employees ?? [];
    const query = search.trim().toLowerCase();
    if (!query) return all;
    return all.filter(
      (e) =>
        (e.name ?? "").toLowerCase().includes(query) ||
        (e.employeeCode ?? "").toLowerCase().includes(query) ||
        (e.departmentName ?? "").toLowerCase().includes(query)
    );
  }, [data, search]);

  const allSelected = employees.length > 0 && employees.every((e) => selected.has(e.employeeId));
  // Bulk actions apply to the visible selection only, so a search/filter never
  // silently assigns employees the user cannot see.
  const selectedVisible = employees.filter((e) => selected.has(e.employeeId));
  const toggle = (employeeId: string) =>
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(employeeId)) next.delete(employeeId);
      else next.add(employeeId);
      return next;
    });

  const step = mode === "week" ? 7 : 30;
  const title = mode === "week"
    ? `${MONTH_NAMES[Number(bounds.from.slice(5, 7)) - 1]} ${bounds.from.slice(0, 4)} · week of ${bounds.from}`
    : `${MONTH_NAMES[Number(bounds.from.slice(5, 7)) - 1]} ${bounds.from.slice(0, 4)}`;

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h3 className="text-sm font-semibold">Roster board</h3>
          <p className="text-xs text-muted-foreground">
            {title} · resolved per day (holiday and weekly off overlaid). Drag a shift onto a cell
            or select employees for a bulk assignment.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <div className="flex rounded-md border bg-card p-0.5" role="group" aria-label="Board range">
            {(["week", "month"] as const).map((value) => (
              <Button
                key={value}
                type="button"
                size="sm"
                variant={mode === value ? "secondary" : "ghost"}
                className="h-7 capitalize"
                aria-pressed={mode === value}
                onClick={() => setMode(value)}
              >
                {value}
              </Button>
            ))}
          </div>
          <Button type="button" variant="outline" size="icon" className="h-8 w-8" aria-label="Previous period"
            onClick={() => setAnchor(addDays(bounds.from, -step))}>
            <ChevronLeft className="h-4 w-4" />
          </Button>
          <Button type="button" variant="outline" size="sm" className="h-8"
            onClick={() => setAnchor(todayStr())}>
            Today
          </Button>
          <Button type="button" variant="outline" size="icon" className="h-8 w-8" aria-label="Next period"
            onClick={() => setAnchor(addDays(bounds.to, 1))}>
            <ChevronRight className="h-4 w-4" />
          </Button>
        </div>
      </div>

      <div className="flex flex-wrap items-center gap-2">
        <Input
          type="search"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          placeholder="Filter employees, codes or departments…"
          aria-label="Filter roster employees"
          className="h-8 w-64 max-w-full bg-card text-sm"
        />
        <div className="flex flex-wrap items-center gap-1.5" aria-label="Shift palette">
          <span className="text-xs text-muted-foreground">Shifts:</span>
          {shifts.map((shift) => (
            <span
              key={shift.id}
              draggable
              onDragStart={(e) => {
                e.dataTransfer.setData("text/shift-id", shift.id);
                e.dataTransfer.effectAllowed = "copy";
              }}
              title={`Drag onto a cell: ${shift.name} ${shift.startTime}–${shift.endTime}`}
              className={cn(
                "inline-flex cursor-grab items-center gap-1 rounded-full border px-2 py-0.5 text-2xs font-medium active:cursor-grabbing",
                shiftTone(shift.id)
              )}
            >
              <GripVertical className="h-3 w-3" aria-hidden="true" />
              {shift.name}
            </span>
          ))}
          {shifts.length === 0 && <span className="text-xs text-muted-foreground">No shifts configured.</span>}
        </div>
      </div>

      {isLoading ? (
        <div className="space-y-2" aria-busy="true">
          {Array.from({ length: 5 }).map((_, i) => (
            <div key={i} className="h-10 animate-pulse rounded-md border bg-muted/30" />
          ))}
        </div>
      ) : isError ? (
        <InlineErrorMessage
          message="Couldn't load the roster board."
          error={error}
          onRetry={() => void refetch()}
        />
      ) : employees.length === 0 ? (
        <EmptyState
          title="No employees on the board"
          description="Employees appear once the directory has live people and your role can read the roster."
        />
      ) : (
        <div className="overflow-x-auto rounded-lg border bg-card">
          <table className="w-full min-w-max border-collapse text-sm">
            <thead>
              <tr className="border-b bg-muted/40 text-left">
                <th scope="col" className="sticky left-0 z-10 min-w-56 bg-muted/40 px-3 py-2">
                  <label className="flex items-center gap-2 text-xs font-medium">
                    <Checkbox
                      checked={allSelected}
                      aria-label="Select all visible employees"
                      onCheckedChange={() =>
                        setSelected(allSelected ? new Set() : new Set(employees.map((e) => e.employeeId)))
                      }
                    />
                    Employee
                  </label>
                </th>
                {days.map((day) => (
                  <th key={day.date} scope="col" className="min-w-24 px-2 py-2 text-center text-xs font-medium">
                    <div className="flex flex-col items-center">
                      <span>{WEEKDAY_SHORT[new Date(`${day.date}T00:00:00`).getDay()]}</span>
                      <span className={cn("tabular-nums", day.date === data?.today && "rounded-full bg-primary px-1.5 text-primary-foreground")}>
                        {dayNumber(day.date)}
                      </span>
                      {day.holidayName && (
                        <span className="mt-0.5 max-w-20 truncate text-2xs font-normal text-warning" title={day.holidayName}>
                          {day.holidayName}
                        </span>
                      )}
                    </div>
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {employees.map((employee) => (
                <tr key={employee.employeeId} className="border-b last:border-b-0">
                  <th scope="row" className="sticky left-0 z-10 bg-card px-3 py-1.5 text-left font-normal">
                    <label className="flex items-center gap-2">
                      <Checkbox
                        checked={selected.has(employee.employeeId)}
                        aria-label={`Select ${employee.name}`}
                        onCheckedChange={() => toggle(employee.employeeId)}
                      />
                      <span className="min-w-0">
                        <span className="block truncate text-sm font-medium">{employee.name}</span>
                        <span className="block truncate text-2xs text-muted-foreground">
                          {employee.employeeCode}
                          {employee.departmentName ? ` · ${employee.departmentName}` : ""}
                        </span>
                      </span>
                    </label>
                  </th>
                  {employee.days.map((cell) => {
                    const label = cellLabel(cell);
                    const canRemove = canManage && cell.source === "EMPLOYEE_ASSIGNMENT" && cell.assignmentId;
                    return (
                      <td
                        key={cell.date}
                        className="p-1"
                        onDragOver={(e) => {
                          if (canManage) {
                            e.preventDefault();
                            e.dataTransfer.dropEffect = "copy";
                          }
                        }}
                        onDrop={(e) => {
                          const shiftId = e.dataTransfer.getData("text/shift-id");
                          if (!canManage || !shiftId) return;
                          e.preventDefault();
                          assignOne.mutate({
                            sourceType: "EMPLOYEE",
                            sourceId: employee.employeeId,
                            shiftId,
                            effectiveFrom: cell.date,
                            effectiveTo: cell.date,
                          });
                        }}
                      >
                        <div
                          title={`${cell.date} · ${cell.source ?? "no source"}`}
                          className={cn(
                            "group relative flex min-h-9 flex-col justify-center rounded-md border px-1.5 py-1 text-center",
                            cell.state === "SHIFT" && shiftTone(cell.shiftId),
                            cell.state === "HOLIDAY" && "border-warning/30 bg-warning-subtle text-warning",
                            cell.state === "WEEKLY_OFF" && "border-dashed bg-muted/40 text-muted-foreground",
                            cell.state === "UNASSIGNED" && "border-dashed text-muted-foreground"
                          )}
                        >
                          <span className="truncate text-2xs font-medium leading-tight">{label.primary}</span>
                          {label.secondary && (
                            <span className="truncate text-2xs leading-tight opacity-80">{label.secondary}</span>
                          )}
                          {canRemove && (
                            <button
                              type="button"
                              aria-label={`Remove assignment for ${employee.name} on ${cell.date}`}
                              className="absolute -right-1 -top-1 rounded-full border bg-card p-0.5 text-danger shadow-xs transition-opacity opacity-100 [@media(hover:hover)]:opacity-0 [@media(hover:hover)]:group-hover:opacity-100 [@media(hover:hover)]:group-focus-within:opacity-100 [@media(hover:hover)]:focus:opacity-100"
                              onClick={() =>
                                cell.assignmentId && removeAssignment.mutate(cell.assignmentId)
                              }
                            >
                              <X className="h-3 w-3" aria-hidden="true" />
                            </button>
                          )}
                        </div>
                      </td>
                    );
                  })}
                </tr>
              ))}
            </tbody>
          </table>
          {data && data.total > employees.length && (
            <p className="border-t px-3 py-2 text-xs text-muted-foreground">
              Showing {employees.length} of {data.total} employees (the board caps at 200).
            </p>
          )}
        </div>
      )}

      {canManage && (
        <BulkActionBar
          count={selectedVisible.length}
          onClear={() => setSelected(new Set())}
          label="employees selected"
        >
          <Select value={bulkShiftId} onValueChange={setBulkShiftId}>
            <SelectTrigger className="h-8 w-48" aria-label="Shift for bulk assignment">
              <SelectValue placeholder="Choose a shift" />
            </SelectTrigger>
            <SelectContent>
              {shifts.map((shift) => (
                <SelectItem key={shift.id} value={shift.id}>
                  {shift.name} ({shift.startTime}–{shift.endTime})
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          <Button
            type="button"
            size="sm"
            disabled={!bulkShiftId || bulkAssign.isPending}
            onClick={() =>
              bulkAssign.mutate({
                employeeIds: selectedVisible.map((e) => e.employeeId),
                shiftId: bulkShiftId,
                effectiveFrom: bounds.from,
                effectiveTo: null,
              })
            }
          >
            {bulkAssign.isPending ? "Assigning…" : `Assign from ${bounds.from}`}
          </Button>
        </BulkActionBar>
      )}

      <p className="text-xs text-muted-foreground">
        Drag-and-drop is a shortcut for mouse users; the checkbox + bulk bar path is keyboard
        accessible. A dropped shift creates a one-day EMPLOYEE assignment, so a later group or
        default change still resolves outside that date.
      </p>
    </div>
  );
}
