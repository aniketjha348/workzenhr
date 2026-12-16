"use client";

// Attendance — shift swap / change request dialog (V13). The requester is
// always the session employee (server-side); the caller picks a target
// employee and/or a requested shift for one future date, plus a reason.
// The target employee uses the employees picker where the caller may read
// it (employees:read), with a plain id input as fallback.

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import { useEmployeeOptions } from "@/modules/employees/ui/use-employee-options";
import type { ShiftRow } from "@/modules/attendance/types";
import { todayStr } from "@/shared/utils/format";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { NONE_VALUE } from "./attendance-shifts-shared";

interface SwapForm {
  targetEmployeeId: string;
  requestedShiftId: string;
  swapDate: string;
  reason: string;
}

export function ShiftSwapDialog({
  open,
  onOpenChange,
  shifts,
  myEmployeeId,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  shifts: ShiftRow[];
  myEmployeeId: string | null;
}) {
  const qc = useQueryClient();
  const [form, setForm] = useState<SwapForm>({
    targetEmployeeId: NONE_VALUE,
    requestedShiftId: NONE_VALUE,
    swapDate: todayStr(),
    reason: "",
  });

  // Dirty baseline for the discard guard: the form as seeded on open.
  const [baseline, setBaseline] = useState("");

  // Re-seed on every open (guarded render-phase reset, as in ShiftDialog).
  const seedKey = open ? "new" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      const next: SwapForm = {
        targetEmployeeId: NONE_VALUE,
        requestedShiftId: NONE_VALUE,
        swapDate: todayStr(),
        reason: "",
      };
      setForm(next);
      setBaseline(JSON.stringify(next));
    }
  }
  const dirty = baseline !== "" && JSON.stringify(form) !== baseline;

  const { data: employeeOptions } = useEmployeeOptions({ status: "ACTIVE", enabled: open });

  // Your own profile is never a valid target (the server refuses self-swaps).
  const targetOptions = (employeeOptions ?? []).filter((e) => e.id !== myEmployeeId);
  const hasTargetPicker = targetOptions.length > 0;
  const targetId = hasTargetPicker
    ? form.targetEmployeeId === NONE_VALUE
      ? ""
      : form.targetEmployeeId
    : form.targetEmployeeId === NONE_VALUE
      ? ""
      : form.targetEmployeeId.trim();
  const requestedShiftId = form.requestedShiftId === NONE_VALUE ? "" : form.requestedShiftId;

  const mutation = useMutation({
    mutationFn: () =>
      api.post("/api/v1/tenant/attendance/shift-swaps", {
        targetEmployeeId: targetId || null,
        requestedShiftId: requestedShiftId || null,
        swapDate: form.swapDate,
        reason: form.reason.trim() || null,
      }),
    onSuccess: () => {
      toast.success("Shift swap requested.");
      onOpenChange(false);
      qc.invalidateQueries({ queryKey: ["att", "shift-swaps"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const valid =
    !!form.swapDate &&
    form.swapDate >= todayStr() &&
    (!!targetId || !!requestedShiftId);

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title="Request a shift swap"
      description="Pick a colleague to swap with and/or the shift you want on that date. A manager reviews the request before anything changes."
      maxWidth="lg"
      dirty={dirty}
      submitting={mutation.isPending}
      onSubmit={() => {
        if (valid && !mutation.isPending) mutation.mutate();
      }}
    >
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="swap-target">Swap with employee (optional)</Label>
            {hasTargetPicker ? (
              <Select
                value={form.targetEmployeeId}
                onValueChange={(v) => setForm({ ...form, targetEmployeeId: v })}
              >
                <SelectTrigger id="swap-target" className="w-full">
                  <SelectValue placeholder="No target employee" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value={NONE_VALUE}>No target employee</SelectItem>
                  {targetOptions.map((e) => (
                    <SelectItem key={e.id} value={e.id}>
                      {e.name} ({e.employeeCode})
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            ) : (
              <Input
                id="swap-target"
                value={form.targetEmployeeId === NONE_VALUE ? "" : form.targetEmployeeId}
                onChange={(e) =>
                  setForm({ ...form, targetEmployeeId: e.target.value || NONE_VALUE })
                }
                placeholder="Target employee ID"
              />
            )}
          </div>

          <div className="space-y-1.5">
            <Label htmlFor="swap-shift">Requested shift (optional)</Label>
            <Select
              value={form.requestedShiftId}
              onValueChange={(v) => setForm({ ...form, requestedShiftId: v })}
            >
              <SelectTrigger id="swap-shift" className="w-full">
                <SelectValue placeholder="No requested shift" />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={NONE_VALUE}>No requested shift</SelectItem>
                {shifts.map((s) => (
                  <SelectItem key={s.id} value={s.id}>
                    {s.name} ({s.startTime}–{s.endTime})
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>

          <div className="space-y-1.5">
            <Label htmlFor="swap-date">Swap date</Label>
            <Input
              id="swap-date"
              type="date"
              value={form.swapDate}
              min={todayStr()}
              onChange={(e) => setForm({ ...form, swapDate: e.target.value })}
            />
            <p className="text-xs text-muted-foreground">
              At least one of a target employee or a requested shift is required.
            </p>
          </div>

          <div className="space-y-1.5">
            <Label htmlFor="swap-reason">Reason (optional)</Label>
            <Textarea
              id="swap-reason"
              value={form.reason}
              onChange={(e) => setForm({ ...form, reason: e.target.value })}
              placeholder="e.g. Covering the late release window that week."
              rows={3}
            />
          </div>
        </div>
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={!valid}>Submit request</FormDialog.Submit>
        </FormDialog.Footer>
    </FormDialog>
  );
}
