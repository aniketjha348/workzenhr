"use client";

// Attendance shift create/edit dialog — moved verbatim from
// AttendanceShifts.tsx (behaviour-preserving UI refactor), then extended
// for the V13 shift fields (type, core hours, auto check-out, expected /
// half-day minutes, weekly off days). Empty optional fields are sent as
// null by the caller (server defaults / unchanged on patch).
import { useState } from "react";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import type { ShiftRow } from "@/modules/attendance/types";
import { cn } from "@/shared/utils/cn";
import {
  AUTO_CHECKOUT_MODE_OPTIONS, SHIFT_TYPE_OPTIONS, WEEKDAY_OPTIONS,
} from "./attendance-shifts-shared";

export interface ShiftForm {
  name: string;
  startTime: string;
  endTime: string;
  breakMinutes: string;
  graceMinutes: string;
  overtimeAfterMinutes: string;
  isDefault: boolean;
  shiftType: string;
  coreStartTime: string;
  coreEndTime: string;
  autoCheckOutMode: string;
  autoCheckOutValue: string;
  expectedHoursMinutes: string;
  halfDayThresholdMinutes: string;
  weeklyOffDays: number[];
}

const EMPTY_FORM: ShiftForm = {
  name: "",
  startTime: "09:00",
  endTime: "18:00",
  breakMinutes: "60",
  graceMinutes: "15",
  overtimeAfterMinutes: "45",
  isDefault: false,
  shiftType: "FIXED",
  coreStartTime: "",
  coreEndTime: "",
  autoCheckOutMode: "NONE",
  autoCheckOutValue: "",
  expectedHoursMinutes: "",
  halfDayThresholdMinutes: "",
  weeklyOffDays: [],
};

function formFromShift(shift: ShiftRow): ShiftForm {
  return {
    name: shift.name,
    startTime: shift.startTime,
    endTime: shift.endTime,
    breakMinutes: String(shift.breakMinutes),
    graceMinutes: String(shift.graceMinutes),
    overtimeAfterMinutes: String(shift.overtimeAfterMinutes),
    isDefault: shift.isDefault,
    shiftType: shift.shiftType ?? "FIXED",
    coreStartTime: shift.coreStartTime ?? "",
    coreEndTime: shift.coreEndTime ?? "",
    autoCheckOutMode: shift.autoCheckOutMode ?? "NONE",
    autoCheckOutValue: shift.autoCheckOutValue ?? "",
    expectedHoursMinutes:
      shift.expectedHoursMinutes != null ? String(shift.expectedHoursMinutes) : "",
    halfDayThresholdMinutes:
      shift.halfDayThresholdMinutes != null ? String(shift.halfDayThresholdMinutes) : "",
    weeklyOffDays: [...(shift.weeklyOffDays ?? [])],
  };
}

/** Blank is allowed (unset); a present value must be 1..1440 minutes. */
function optionalMinutesValid(value: string): boolean {
  const trimmed = value.trim();
  if (trimmed === "") return true;
  const n = Number(trimmed);
  return Number.isInteger(n) && n >= 1 && n <= 1440;
}

export function ShiftDialog({
  open,
  onOpenChange,
  shift,
  loading,
  onSave,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  shift: ShiftRow | null;
  loading: boolean;
  onSave: (form: ShiftForm) => void;
}) {
  const [form, setForm] = useState<ShiftForm>(EMPTY_FORM);

  // Re-seed the form whenever the dialog opens on a (different) shift —
  // guarded render-phase reset (React docs pattern), not an effect.
  const seedKey = open ? (shift?.id ?? "new") : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  // Dirty baseline for the discard guard: the form as seeded on open.
  const [baseline, setBaseline] = useState("");
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      const next: ShiftForm = shift ? formFromShift(shift) : EMPTY_FORM;
      setForm(next);
      setBaseline(JSON.stringify(next));
    }
  }
  const dirty = baseline !== "" && JSON.stringify(form) !== baseline;

  const coreValid = (form.coreStartTime === "") === (form.coreEndTime === "");
  const autoValueValid =
    form.autoCheckOutMode === "FIXED_TIME"
      ? /^([01]\d|2[0-3]):[0-5]\d$/.test(form.autoCheckOutValue)
      : form.autoCheckOutMode === "AFTER_DURATION"
        ? optionalMinutesValid(form.autoCheckOutValue) && form.autoCheckOutValue.trim() !== ""
        : true;
  const expected = form.expectedHoursMinutes.trim() ? Number(form.expectedHoursMinutes) : null;
  const halfDay = form.halfDayThresholdMinutes.trim() ? Number(form.halfDayThresholdMinutes) : null;
  const pairValid = expected == null || halfDay == null || halfDay <= expected;

  const valid =
    form.name.trim().length > 0 &&
    !!form.startTime &&
    !!form.endTime &&
    coreValid &&
    autoValueValid &&
    optionalMinutesValid(form.expectedHoursMinutes) &&
    optionalMinutesValid(form.halfDayThresholdMinutes) &&
    pairValid;

  const needsAutoValue =
    form.autoCheckOutMode === "FIXED_TIME" || form.autoCheckOutMode === "AFTER_DURATION";

  const toggleWeeklyOffDay = (value: number) =>
    setForm((prev) => ({
      ...prev,
      weeklyOffDays: prev.weeklyOffDays.includes(value)
        ? prev.weeklyOffDays.filter((x) => x !== value)
        : [...prev.weeklyOffDays, value],
    }));

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title={shift ? `Edit ${shift.name}` : "Add shift"}
      description="The default shift is applied to everyone without an explicit assignment."
      maxWidth="lg"
      className="max-h-[90vh] overflow-y-auto"
      dirty={dirty}
      submitting={loading}
      footer={null}
      onSubmit={() => {
        if (valid) onSave(form);
      }}
    >
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="shift-name">Name</Label>
            <Input
              id="shift-name"
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
              placeholder="e.g. General (9–6)"
            />
          </div>
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="shift-type">Shift type</Label>
              <Select value={form.shiftType} onValueChange={(v) => setForm({ ...form, shiftType: v })}>
                <SelectTrigger id="shift-type" className="w-full">
                  <SelectValue placeholder="Choose a type" />
                </SelectTrigger>
                <SelectContent>
                  {SHIFT_TYPE_OPTIONS.map((o) => (
                    <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1.5">
              <Label>Default shift</Label>
              <div className="flex h-9 items-center justify-between rounded-md border bg-card px-3">
                <span className="text-sm text-muted-foreground">{form.isDefault ? "Yes" : "No"}</span>
                <Switch checked={form.isDefault} onCheckedChange={(v) => setForm({ ...form, isDefault: v })} aria-label="Default shift" />
              </div>
            </div>
          </div>
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="shift-start">Start time</Label>
              <Input id="shift-start" type="time" value={form.startTime} onChange={(e) => setForm({ ...form, startTime: e.target.value })} />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="shift-end">End time</Label>
              <Input id="shift-end" type="time" value={form.endTime} onChange={(e) => setForm({ ...form, endTime: e.target.value })} />
            </div>
          </div>
          <div className="space-y-1.5">
            <Label>Core hours (optional)</Label>
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <div className="space-y-1.5">
                <Label htmlFor="shift-core-start" className="text-xs text-muted-foreground">Core start</Label>
                <Input id="shift-core-start" type="time" value={form.coreStartTime} onChange={(e) => setForm({ ...form, coreStartTime: e.target.value })} />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="shift-core-end" className="text-xs text-muted-foreground">Core end</Label>
                <Input id="shift-core-end" type="time" value={form.coreEndTime} onChange={(e) => setForm({ ...form, coreEndTime: e.target.value })} />
              </div>
            </div>
            <p className="text-xs text-muted-foreground">Set both or neither — the window everyone must overlap.</p>
          </div>
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
            <div className="space-y-1.5">
              <Label htmlFor="shift-break">Break (min)</Label>
              <Input id="shift-break" type="number" min={0} max={600} value={form.breakMinutes} onChange={(e) => setForm({ ...form, breakMinutes: e.target.value })} />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="shift-grace">Grace (min)</Label>
              <Input id="shift-grace" type="number" min={0} max={240} value={form.graceMinutes} onChange={(e) => setForm({ ...form, graceMinutes: e.target.value })} />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="shift-ot">OT after (min)</Label>
              <Input id="shift-ot" type="number" min={0} max={600} value={form.overtimeAfterMinutes} onChange={(e) => setForm({ ...form, overtimeAfterMinutes: e.target.value })} />
            </div>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="shift-auto-mode">Auto check-out</Label>
            <Select
              value={form.autoCheckOutMode}
              onValueChange={(v) => setForm({ ...form, autoCheckOutMode: v, autoCheckOutValue: "" })}
            >
              <SelectTrigger id="shift-auto-mode" className="w-full">
                <SelectValue placeholder="Choose a mode" />
              </SelectTrigger>
              <SelectContent>
                {AUTO_CHECKOUT_MODE_OPTIONS.map((o) => (
                  <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          {needsAutoValue && (
            <div className="space-y-1.5">
              <Label htmlFor="shift-auto-value">
                {form.autoCheckOutMode === "FIXED_TIME" ? "Auto check-out time" : "Minutes after check-in"}
              </Label>
              {form.autoCheckOutMode === "FIXED_TIME" ? (
                <Input
                  id="shift-auto-value"
                  type="time"
                  value={form.autoCheckOutValue}
                  onChange={(e) => setForm({ ...form, autoCheckOutValue: e.target.value })}
                />
              ) : (
                <Input
                  id="shift-auto-value"
                  type="number"
                  min={1}
                  max={1440}
                  value={form.autoCheckOutValue}
                  onChange={(e) => setForm({ ...form, autoCheckOutValue: e.target.value })}
                  placeholder="e.g. 540"
                />
              )}
              <p className="text-xs text-muted-foreground">
                {form.autoCheckOutMode === "FIXED_TIME"
                  ? "Forgotten check-outs are closed at this time once the day is closed."
                  : "Forgotten check-outs are closed this many minutes after check-in (1–1440)."}
              </p>
            </div>
          )}
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-1.5">
              <Label htmlFor="shift-expected">Expected hours (min)</Label>
              <Input
                id="shift-expected"
                type="number"
                min={1}
                max={1440}
                value={form.expectedHoursMinutes}
                onChange={(e) => setForm({ ...form, expectedHoursMinutes: e.target.value })}
                placeholder="Optional"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="shift-half-day">Half-day below (min)</Label>
              <Input
                id="shift-half-day"
                type="number"
                min={1}
                max={1440}
                value={form.halfDayThresholdMinutes}
                onChange={(e) => setForm({ ...form, halfDayThresholdMinutes: e.target.value })}
                placeholder="Optional"
              />
            </div>
          </div>
          <p className="-mt-2 text-xs text-muted-foreground">
            Worked minutes below the half-day threshold count as a half day.
          </p>
          <div className="space-y-1.5">
            <Label id="shift-weekly-off-label">Weekly off days</Label>
            <div role="group" aria-labelledby="shift-weekly-off-label" className="flex flex-wrap items-center gap-1.5">
              {WEEKDAY_OPTIONS.map((d) => {
                const selected = form.weeklyOffDays.includes(d.value);
                return (
                  <button
                    key={d.value}
                    type="button"
                    aria-pressed={selected}
                    onClick={() => toggleWeeklyOffDay(d.value)}
                    className={cn(
                      "rounded-md border px-3 py-1.5 text-xs font-medium transition-colors",
                      selected
                        ? "border-primary bg-primary/10 text-primary-strong"
                        : "border-border bg-card text-muted-foreground hover:border-primary/50 hover:text-foreground"
                    )}
                  >
                    {d.label}
                  </button>
                );
              })}
            </div>
            <p className="text-xs text-muted-foreground">
              {form.weeklyOffDays.length === 0
                ? "No days selected — the tenant working week applies."
                : "These days are weekly offs for people on this shift."}
            </p>
          </div>
        </div>
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={!valid}>
            {shift ? "Save changes" : "Create shift"}
          </FormDialog.Submit>
        </FormDialog.Footer>
    </FormDialog>
  );
}
