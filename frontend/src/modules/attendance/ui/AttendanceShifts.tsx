"use client";

// Attendance — "Shifts" tab (attendance:manage_shifts). Shift definitions
// CRUD: one default shift per tenant (server enforces the single default).
// Below the definitions sits the per-employee roster: everyone follows the
// default shift until an explicit assignment is made (attendance:manage_shifts).

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { Column } from "@/components/shared/DataTable";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { Button } from "@/components/ui/button";
import type { ShiftRow } from "@/modules/attendance/types";
import {
  EMPTY_ROSTER_ROWS,
  EMPTY_SHIFT_ROWS,
  rosterRowKey,
  shiftRowKey,
  type RosterRow,
  type ShiftRowWithCount,
  type ShiftsResponse,
} from "./attendance-shifts-shared";
import { AssignShiftDialog } from "./AssignShiftDialog";
import { buildRosterColumns, buildShiftColumns } from "./attendance-shift-columns";
import { ShiftAssignmentsSection } from "./ShiftAssignments";
import { ShiftDialog, type ShiftForm } from "./ShiftDialog";

export type { ShiftForm };

export function ShiftsTab() {
  const qc = useQueryClient();
  const permissions = usePermissions();
  const canManage = hasPerm(permissions, "attendance:manage_shifts");
  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ["att", "shifts"],
    queryFn: () => api.get<ShiftsResponse>("/api/v1/tenant/attendance/shifts"),
  });

  const [editing, setEditing] = useState<ShiftRow | null>(null);
  const [dialogOpen, setDialogOpen] = useState(false);
  const [deleting, setDeleting] = useState<ShiftRow | null>(null);
  const [assigning, setAssigning] = useState<RosterRow | null>(null);
  const [assignOpen, setAssignOpen] = useState(false);

  const save = useMutation({
    mutationFn: (form: ShiftForm) => {
      // V13 fields: blank optionals go as null (server defaults on create,
      // unchanged on patch); the auto check-out value only applies to the
      // two modes that take one.
      const needsAutoValue =
        form.autoCheckOutMode === "FIXED_TIME" || form.autoCheckOutMode === "AFTER_DURATION";
      const body = {
        name: form.name.trim(),
        startTime: form.startTime,
        endTime: form.endTime,
        breakMinutes: Number(form.breakMinutes) || 0,
        graceMinutes: Number(form.graceMinutes) || 0,
        overtimeAfterMinutes: Number(form.overtimeAfterMinutes) || 0,
        isDefault: form.isDefault,
        shiftType: form.shiftType,
        coreStartTime: form.coreStartTime || null,
        coreEndTime: form.coreEndTime || null,
        autoCheckOutMode: form.autoCheckOutMode,
        autoCheckOutValue: needsAutoValue ? form.autoCheckOutValue.trim() : null,
        expectedHoursMinutes: form.expectedHoursMinutes.trim()
          ? Number(form.expectedHoursMinutes)
          : null,
        halfDayThresholdMinutes: form.halfDayThresholdMinutes.trim()
          ? Number(form.halfDayThresholdMinutes)
          : null,
        weeklyOffDays: [...form.weeklyOffDays].sort((a, b) => a - b),
      };
      return editing
        ? api.patch(`/api/v1/tenant/attendance/shifts/${editing.id}`, body)
        : api.post("/api/v1/tenant/attendance/shifts", body);
    },
    onSuccess: () => {
      toast.success(editing ? "Shift updated." : "Shift created.");
      setDialogOpen(false);
      qc.invalidateQueries({ queryKey: ["att", "shifts"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const remove = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/tenant/attendance/shifts/${id}`),
    onSuccess: () => {
      toast.success("Shift deleted.");
      setDeleting(null);
      qc.invalidateQueries({ queryKey: ["att", "shifts"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const assign = useMutation({
    mutationFn: (v: { employeeId: string; shiftId: string | null }) =>
      api.post("/api/v1/tenant/attendance/shifts/assign", v),
    onSuccess: (_res, vars) => {
      toast.success(vars.shiftId ? "Shift assigned." : "Assignment cleared — the default shift now applies.");
      setAssignOpen(false);
      qc.invalidateQueries({ queryKey: ["att", "shifts"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const shifts = data?.rows ?? EMPTY_SHIFT_ROWS;
  const defaultShiftName = shifts.find((s) => s.isDefault)?.name ?? null;
  const roster = data?.roster ?? null;
  const rosterRows = roster?.rows ?? EMPTY_ROSTER_ROWS;
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  // Tier B: the actions column captures only the stable `setEditing` /
  // `setDialogOpen` / `setDeleting` setters.
  // G1: without manage_shifts the edit/delete actions column is dropped
  // entirely (server remains authoritative).
  const columns = useMemo<Column<ShiftRowWithCount>[]>(() => {
    const all = buildShiftColumns({ setEditing, setDialogOpen, setDeleting });
    return canManage ? all : all.filter((c) => c.key !== "actions");
  }, [setEditing, setDialogOpen, setDeleting, canManage]);

  // Tier C: the actions column is gated on the `canManage` permission
  // primitive and the shift cell reads the `defaultShiftName` primitive —
  // both deps recompute on change. The two setters are stable.
  const rosterColumns = useMemo<Column<RosterRow>[]>(
    () => buildRosterColumns({ canManage, defaultShiftName, setAssigning, setAssignOpen }),
    [canManage, defaultShiftName, setAssigning, setAssignOpen],
  );

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between gap-2">
        <p className="text-sm text-muted-foreground">
          Shifts drive late, overtime and work-duration calculations for attendance.
        </p>
        {canManage && (
          <Button
            onClick={() => {
              setEditing(null);
              setDialogOpen(true);
            }}
          >
            <Plus className="mr-1.5 h-4 w-4" /> Add shift
          </Button>
        )}
      </div>

      {shifts.length === 0 && !isLoading && !isError ? (
        <EmptyState
          title="No shifts configured"
          description="Create at least one shift — the default shift is used for check-in calculations."
        />
      ) : (
        <DataTable columns={columns} rows={shifts} loading={isLoading} error={isError} onRetry={handleRetry} rowKey={shiftRowKey} compact />
      )}

      <div className="space-y-3">
        <div>
          <h3 className="text-sm font-semibold">Roster</h3>
          <p className="text-xs text-muted-foreground">
            Employees without an assigned shift follow the default shift
            {defaultShiftName ? ` (${defaultShiftName})` : ""}. Deleting a shift moves its people back to the default.
          </p>
        </div>
        <DataTable
          columns={rosterColumns}
          rows={rosterRows}
          loading={isLoading}
          error={isError}
          onRetry={handleRetry}
          rowKey={rosterRowKey}
          compact
          emptyTitle="No employees"
          emptyDescription="Employees appear here as soon as they are added to the directory."
        />
        {roster && roster.total > rosterRows.length && (
          <p className="text-xs text-muted-foreground">
            Showing the first {rosterRows.length} of {roster.total} employees.
          </p>
        )}
      </div>

      <ShiftAssignmentsSection shifts={shifts} />

      <ShiftDialog
        open={dialogOpen}
        onOpenChange={setDialogOpen}
        shift={editing}
        loading={save.isPending}
        onSave={(form) => save.mutate(form)}
      />

      <AssignShiftDialog
        open={assignOpen}
        onOpenChange={setAssignOpen}
        employee={assigning}
        shifts={shifts}
        defaultShiftName={defaultShiftName}
        loading={assign.isPending}
        onAssign={(shiftId) => assigning && assign.mutate({ employeeId: assigning.employeeId, shiftId })}
      />

      <ConfirmDialog
        open={!!deleting}
        onOpenChange={(open) => !open && setDeleting(null)}
        title={`Delete shift "${deleting?.name ?? ""}"?`}
        description="Employees on this shift fall back to the default. This cannot be undone."
        confirmLabel="Delete shift"
        destructive
        onConfirm={async () => {
          if (deleting) await remove.mutateAsync(deleting.id);
        }}
      />
    </div>
  );
}
