"use client";

// Attendance shift and roster table columns — moved verbatim from
// AttendanceShifts.tsx (behaviour-preserving UI refactor) as column
// builder factories called from the tab's useMemo hooks.
import type { Dispatch, SetStateAction } from "react";
import { Pencil, Trash2 } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import type { Column } from "@/components/shared/DataTable";
import { UserAvatar } from "@/components/shared/UserAvatar";
import type { ShiftRow } from "@/modules/attendance/types";
import type { RosterRow, ShiftRowWithCount } from "./attendance-shifts-shared";

export function buildShiftColumns({
  setEditing,
  setDialogOpen,
  setDeleting,
}: {
  setEditing: Dispatch<SetStateAction<ShiftRow | null>>;
  setDialogOpen: Dispatch<SetStateAction<boolean>>;
  setDeleting: Dispatch<SetStateAction<ShiftRow | null>>;
}): Column<ShiftRowWithCount>[] {
  return [
      {
        key: "name",
        header: "Shift",
        render: (s) => (
          <span className="font-medium">
            {s.name} {s.isDefault && <Badge className="ml-1.5 bg-primary/10 text-primary-strong hover:bg-primary/10">Default</Badge>}
          </span>
        ),
      },
      {
        key: "window",
        header: "Window",
        render: (s) => (
          <span className="tabular-nums">
            {s.startTime}–{s.endTime}
          </span>
        ),
      },
      { key: "break", header: "Break", className: "tabular-nums", render: (s) => `${s.breakMinutes}m` },
      { key: "grace", header: "Grace", className: "tabular-nums", render: (s) => `${s.graceMinutes}m` },
      { key: "ot", header: "OT after", className: "tabular-nums", render: (s) => `${s.overtimeAfterMinutes}m` },
      {
        key: "people",
        header: "People",
        render: (s) =>
          s.assignedCount ? (
            <Badge variant="outline" className="font-normal text-muted-foreground">
              {s.assignedCount} {s.assignedCount === 1 ? "person" : "people"}
            </Badge>
          ) : (
            <span className="text-muted-foreground">—</span>
          ),
      },
      {
        key: "actions",
        header: "",
        className: "w-24 text-right",
        render: (s) => (
          <div className="flex justify-end gap-1">
            <Button
              variant="ghost"
              size="icon"
              className="h-8 w-8"
              aria-label={`Edit ${s.name}`}
              onClick={() => {
                setEditing(s);
                setDialogOpen(true);
              }}
            >
              <Pencil className="h-4 w-4" aria-hidden="true" />
            </Button>
            <Button
              variant="ghost"
              size="icon"
              className="h-8 w-8 text-danger hover:text-danger dark:text-danger"
              aria-label={`Delete ${s.name}`}
              onClick={() => setDeleting(s)}
            >
              <Trash2 className="h-4 w-4" aria-hidden="true" />
            </Button>
          </div>
        ),
      },
  ];
}

export function buildRosterColumns({
  canManage,
  defaultShiftName,
  setAssigning,
  setAssignOpen,
}: {
  canManage: boolean;
  defaultShiftName: string | null;
  setAssigning: Dispatch<SetStateAction<RosterRow | null>>;
  setAssignOpen: Dispatch<SetStateAction<boolean>>;
}): Column<RosterRow>[] {
  return [
      {
        key: "employee",
        header: "Employee",
        render: (r) => (
          <div className="flex items-center gap-2.5">
            <UserAvatar name={r.name} className="h-7 w-7" />
            <div className="min-w-0">
              <p className="truncate font-medium">{r.name}</p>
              <p className="text-xs text-muted-foreground">{r.employeeCode}</p>
            </div>
          </div>
        ),
      },
      {
        key: "department",
        header: "Department",
        render: (r) =>
          r.departmentName ?? <span className="text-muted-foreground">—</span>,
      },
      {
        key: "shift",
        header: "Shift",
        render: (r) =>
          r.shiftId && r.shiftName ? (
            <Badge variant="outline" className="font-medium">{r.shiftName}</Badge>
          ) : (
            <Badge
              variant="outline"
              className="border-dashed font-normal text-muted-foreground"
            >
              Default{defaultShiftName ? ` (${defaultShiftName})` : ""}
            </Badge>
          ),
      },
      ...(canManage
        ? [
            {
              key: "actions",
              header: "",
              className: "w-28 text-right",
              render: (r: RosterRow) => (
                <Button
                  variant="ghost"
                  size="sm"
                  className="h-8"
                  aria-label={`Assign shift to ${r.name}`}
                  onClick={() => {
                    setAssigning(r);
                    setAssignOpen(true);
                  }}
                >
                  Assign shift
                </Button>
              ),
            } satisfies Column<RosterRow>,
          ]
        : []),
  ];
}
