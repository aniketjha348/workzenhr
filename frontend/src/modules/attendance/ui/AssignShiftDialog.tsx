"use client";

// Attendance per-employee shift assignment dialog — moved verbatim from
// AttendanceShifts.tsx (behaviour-preserving UI refactor).
import { useState } from "react";
import { FormDialog } from "@/components/shared/FormDialog";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import type { ShiftRow } from "@/modules/attendance/types";
import { DEFAULT_SHIFT_VALUE, type RosterRow } from "./attendance-shifts-shared";

export function AssignShiftDialog({
  open,
  onOpenChange,
  employee,
  shifts,
  defaultShiftName,
  loading,
  onAssign,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  employee: RosterRow | null;
  shifts: ShiftRow[];
  defaultShiftName: string | null;
  loading: boolean;
  onAssign: (shiftId: string | null) => void;
}) {
  const [value, setValue] = useState<string>(DEFAULT_SHIFT_VALUE);

  // Same guarded render-phase reset as ShiftDialog — re-seed on open.
  const seedKey = open ? (employee?.employeeId ?? null) : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) setValue(employee?.shiftId ?? DEFAULT_SHIFT_VALUE);
  }

  const unchanged = value === (employee?.shiftId ?? DEFAULT_SHIFT_VALUE);

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title="Assign shift"
      description={employee ? `Choose the shift for ${employee.name} (${employee.employeeCode}).` : "Choose a shift for this employee."}
      maxWidth="md"
      dirty={!unchanged}
      submitting={loading}
      footer={null}
      onSubmit={() => {
        if (!unchanged && !loading) onAssign(value === DEFAULT_SHIFT_VALUE ? null : value);
      }}
    >
        <div className="space-y-1.5">
          <Label htmlFor="assign-shift">Shift</Label>
          <Select value={value} onValueChange={setValue}>
            <SelectTrigger id="assign-shift" className="w-full">
              <SelectValue placeholder="Choose a shift" />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={DEFAULT_SHIFT_VALUE}>
                Default shift{defaultShiftName ? ` — ${defaultShiftName}` : " (clear assignment)"}
              </SelectItem>
              {shifts.map((s) => (
                <SelectItem key={s.id} value={s.id}>
                  {s.name} ({s.startTime}–{s.endTime})
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          <p className="text-xs text-muted-foreground">
            The default shift applies to everyone without an explicit assignment.
          </p>
        </div>
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={unchanged}>
            {value === DEFAULT_SHIFT_VALUE ? "Use default" : "Assign shift"}
          </FormDialog.Submit>
        </FormDialog.Footer>
    </FormDialog>
  );
}
