"use client";

// Attendance — effective-dated shift assignment create dialog (V13).
// The source id is picked from the existing employee/org option lists when
// the caller may read them (employees:read / org:read); otherwise a plain
// id input is shown so managers with only attendance:manage_shifts can
// still create the row (the server validates the target).

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type {
  DepartmentDTO, DesignationDTO, EmployeeOptionDTO, LocationDTO, TeamDTO,
} from "@/modules/employees/types";
import type { ShiftAssignmentSourceType, ShiftRow } from "@/modules/attendance/types";
import { todayStr } from "@/shared/utils/format";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { ASSIGNMENT_SOURCE_TYPE_OPTIONS } from "./attendance-shifts-shared";

interface AssignmentForm {
  sourceType: ShiftAssignmentSourceType;
  sourceId: string;
  shiftId: string;
  effectiveFrom: string;
  effectiveTo: string;
}

const EMPTY_FORM: AssignmentForm = {
  sourceType: "EMPLOYEE",
  sourceId: "",
  shiftId: "",
  effectiveFrom: todayStr(),
  effectiveTo: "",
};

interface OrgOptions {
  departments: DepartmentDTO[];
  designations: DesignationDTO[];
  teams: TeamDTO[];
  locations: LocationDTO[];
}

export function ShiftAssignmentDialog({
  open,
  onOpenChange,
  shifts,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  shifts: ShiftRow[];
}) {
  const qc = useQueryClient();
  const [form, setForm] = useState<AssignmentForm>(EMPTY_FORM);

  // Re-seed on every open (guarded render-phase reset, as in ShiftDialog).
  const seedKey = open ? "new" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) setForm({ ...EMPTY_FORM, effectiveFrom: todayStr() });
  }

  const { data: employeeOptions } = useQuery({
    queryKey: ["att", "assignment-dialog", "employees"],
    queryFn: () =>
      api.get<{ rows: EmployeeOptionDTO[] }>("/api/v1/tenant/employees/options?limit=200&status=ACTIVE"),
    enabled: open,
    staleTime: 5 * 60_000,
  });

  const { data: orgOptions } = useQuery({
    queryKey: ["att", "assignment-dialog", "organization"],
    queryFn: () => api.get<OrgOptions>("/api/v1/tenant/organization"),
    enabled: open,
    staleTime: 5 * 60_000,
  });

  const sourceSelectOptions: { value: string; label: string }[] =
    form.sourceType === "EMPLOYEE"
      ? (employeeOptions?.rows ?? []).map((e) => ({
          value: e.id,
          label: `${e.name} (${e.employeeCode})`,
        }))
      : form.sourceType === "DEPARTMENT"
        ? (orgOptions?.departments ?? []).map((d) => ({ value: d.id, label: d.name }))
        : form.sourceType === "TEAM"
          ? (orgOptions?.teams ?? []).map((t) => ({ value: t.id, label: t.name }))
          : form.sourceType === "LOCATION"
            ? (orgOptions?.locations ?? []).map((l) => ({ value: l.id, label: l.name }))
            : (orgOptions?.designations ?? []).map((d) => ({ value: d.id, label: d.title }));

  const sourceLabel =
    ASSIGNMENT_SOURCE_TYPE_OPTIONS.find((o) => o.value === form.sourceType)?.label ?? "Source";

  const mutation = useMutation({
    mutationFn: () =>
      api.post("/api/v1/tenant/attendance/shifts/assignments", {
        sourceType: form.sourceType,
        sourceId: form.sourceId.trim(),
        shiftId: form.shiftId,
        effectiveFrom: form.effectiveFrom,
        effectiveTo: form.effectiveTo || null,
      }),
    onSuccess: () => {
      toast.success("Shift assignment created.");
      onOpenChange(false);
      qc.invalidateQueries({ queryKey: ["att", "shift-assignments"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const valid =
    form.sourceId.trim().length > 0 &&
    !!form.shiftId &&
    !!form.effectiveFrom &&
    (!form.effectiveTo || form.effectiveTo >= form.effectiveFrom);

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Add shift assignment</DialogTitle>
          <DialogDescription>
            Effective-dated assignment. Resolution order: employee, then department, team,
            location and designation, then the legacy assignment and the default shift.
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-1.5">
              <Label htmlFor="assignment-source-type">Applies to</Label>
              <Select
                value={form.sourceType}
                onValueChange={(v) =>
                  setForm({ ...form, sourceType: v as ShiftAssignmentSourceType, sourceId: "" })
                }
              >
                <SelectTrigger id="assignment-source-type" className="w-full">
                  <SelectValue placeholder="Choose source" />
                </SelectTrigger>
                <SelectContent>
                  {ASSIGNMENT_SOURCE_TYPE_OPTIONS.map((o) => (
                    <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="assignment-source">Shift</Label>
              <Select value={form.shiftId} onValueChange={(v) => setForm({ ...form, shiftId: v })}>
                <SelectTrigger id="assignment-source" className="w-full">
                  <SelectValue placeholder="Choose a shift" />
                </SelectTrigger>
                <SelectContent>
                  {shifts.map((s) => (
                    <SelectItem key={s.id} value={s.id}>
                      {s.name} ({s.startTime}–{s.endTime})
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
          </div>

          <div className="space-y-1.5">
            <Label htmlFor="assignment-source-id">{sourceLabel}</Label>
            {sourceSelectOptions.length > 0 ? (
              <Select value={form.sourceId} onValueChange={(v) => setForm({ ...form, sourceId: v })}>
                <SelectTrigger id="assignment-source-id" className="w-full">
                  <SelectValue placeholder={`Choose a ${sourceLabel.toLowerCase()}`} />
                </SelectTrigger>
                <SelectContent>
                  {sourceSelectOptions.map((o) => (
                    <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            ) : (
              <Input
                id="assignment-source-id"
                value={form.sourceId}
                onChange={(e) => setForm({ ...form, sourceId: e.target.value })}
                placeholder={`${sourceLabel} ID`}
              />
            )}
            {sourceSelectOptions.length === 0 && (
              <p className="text-xs text-muted-foreground">
                No option list is available for your role — enter the {sourceLabel.toLowerCase()} ID directly.
              </p>
            )}
          </div>

          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-1.5">
              <Label htmlFor="assignment-from">Effective from</Label>
              <Input
                id="assignment-from"
                type="date"
                value={form.effectiveFrom}
                onChange={(e) => setForm({ ...form, effectiveFrom: e.target.value })}
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="assignment-to">Effective to (optional)</Label>
              <Input
                id="assignment-to"
                type="date"
                value={form.effectiveTo}
                min={form.effectiveFrom || undefined}
                onChange={(e) => setForm({ ...form, effectiveTo: e.target.value })}
              />
            </div>
          </div>
          <p className="text-xs text-muted-foreground">
            Leave “effective to” blank for an open-ended assignment.
          </p>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton loading={mutation.isPending} disabled={!valid} onClick={() => mutation.mutate()}>
            Create assignment
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
