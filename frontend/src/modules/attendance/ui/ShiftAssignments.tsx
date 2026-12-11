"use client";

// Attendance — "Shifts" tab, effective-dated assignments section (V13,
// attendance:manage_shifts): create/list/delete assignment rows plus a
// resolve preview (employee + date → shift and winning source).

import { useCallback, useMemo, useState } from "react";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus, Trash2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import type { ListResponse } from "@/shared/types/common.types";
import type {
  EffectiveShiftAssignmentDTO, ShiftResolutionDTO, ShiftRow,
} from "@/modules/attendance/types";
import { fmtDate, todayStr } from "@/shared/utils/format";
import type { Column } from "@/components/shared/DataTable";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { MutButton } from "@/components/shared/MutButton";
import { ShiftAssignmentDialog } from "./ShiftAssignmentDialog";

const EMPTY_ASSIGNMENT_ROWS: EffectiveShiftAssignmentDTO[] = [];
const assignmentRowKey = (r: EffectiveShiftAssignmentDTO) => r.id;

interface ResolveResponse {
  resolution: ShiftResolutionDTO;
}

export function ShiftAssignmentsSection({ shifts }: { shifts: ShiftRow[] }) {
  const qc = useQueryClient();
  // G1 defence-in-depth: mirror the Shifts page gate inside the section.
  const canManage = hasPerm(usePermissions(), "attendance:manage_shifts");
  const [createOpen, setCreateOpen] = useState(false);
  const [deleting, setDeleting] = useState<EffectiveShiftAssignmentDTO | null>(null);
  const [page, setPage] = useState(1);

  // Resolve-preview form (employee + date).
  const [previewEmployeeId, setPreviewEmployeeId] = useState("");
  const [previewDate, setPreviewDate] = useState(todayStr());

  const { data: employeeOptions, isError: employeesIsError } = useQuery({
    queryKey: ["att", "shift-assignments", "employees"],
    queryFn: () =>
      api.get<{ rows: EmployeeOptionDTO[] }>("/api/v1/tenant/employees/options?limit=200&status=ACTIVE"),
    staleTime: 5 * 60_000,
  });

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ["att", "shift-assignments", page],
    queryFn: () =>
      api.get<ListResponse<EffectiveShiftAssignmentDTO>>(
        `/api/v1/tenant/attendance/shifts/assignments?page=${page}&pageSize=15`
      ),
    placeholderData: keepPreviousData,
  });
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const remove = useMutation({
    mutationFn: (id: string) =>
      api.del(`/api/v1/tenant/attendance/shifts/assignments/${id}`),
    onSuccess: () => {
      toast.success("Assignment deleted.");
      setDeleting(null);
      qc.invalidateQueries({ queryKey: ["att", "shift-assignments"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const resolvePreview = useMutation({
    mutationFn: (v: { employeeId: string; date: string }) => {
      const params = new URLSearchParams({ employeeId: v.employeeId, date: v.date });
      return api.get<ResolveResponse>(
        `/api/v1/tenant/attendance/shifts/assignments/resolve?${params.toString()}`
      );
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const shiftNameById = useMemo(() => {
    const map = new Map<string, string>();
    for (const s of shifts) map.set(s.id, s.name);
    return map;
  }, [shifts]);

  const columns = useMemo<Column<EffectiveShiftAssignmentDTO>[]>(
    () => [
      {
        key: "source",
        header: "Applies to",
        render: (r) => (
          <div className="min-w-0">
            <Badge variant="outline" className="font-medium">{r.sourceType}</Badge>
            <p className="mt-1 truncate font-mono text-xs text-muted-foreground">
              {r.employeeId ?? r.sourceId}
            </p>
          </div>
        ),
      },
      {
        key: "shift",
        header: "Shift",
        render: (r) => (
          <span className="font-medium">
            {shiftNameById.get(r.shiftId) ?? r.shiftId}
          </span>
        ),
      },
      {
        key: "effective",
        header: "Effective",
        render: (r) => (
          <span className="tabular-nums">
            {fmtDate(r.effectiveFrom)}
            {r.effectiveTo ? ` – ${fmtDate(r.effectiveTo)}` : " – ongoing"}
          </span>
        ),
      },
      {
        key: "actions",
        header: "",
        className: "w-10 text-right",
        render: (r) =>
          canManage ? (
            <Button
              variant="ghost"
              size="icon"
              className="h-8 w-8 text-danger hover:text-danger dark:text-danger"
              aria-label={`Delete assignment for ${shiftNameById.get(r.shiftId) ?? r.shiftId}`}
              onClick={() => setDeleting(r)}
            >
              <Trash2 className="h-4 w-4" />
            </Button>
          ) : (
            <span className="text-muted-foreground">—</span>
          ),
      },
    ],
    [shiftNameById, canManage],
  );

  const resolution = resolvePreview.data?.resolution ?? null;
  const previewEmployees = employeeOptions?.rows ?? [];

  return (
    <div className="space-y-3">
      <div className="flex items-start justify-between gap-2">
        <div>
          <h3 className="text-sm font-semibold">Effective-dated assignments</h3>
          <p className="text-xs text-muted-foreground">
            Group and per-employee assignments with effective dates. Resolution order:
            employee, department, team, location, designation, then the legacy
            assignment and the default shift.
          </p>
        </div>
        {canManage && (
          <Button onClick={() => setCreateOpen(true)}>
            <Plus className="mr-1.5 h-4 w-4" /> Add assignment
          </Button>
        )}
      </div>

      <DataTable
        columns={columns}
        rows={data?.rows ?? EMPTY_ASSIGNMENT_ROWS}
        loading={isLoading}
        error={isError}
        onRetry={handleRetry}
        rowKey={assignmentRowKey}
        page={data?.page}
        total={data?.total}
        pageSize={data?.pageSize ?? 15}
        onPageChange={setPage}
        compact
        emptyTitle="No assignments yet"
        emptyDescription="Assignments appear here once an employee or group is mapped to a shift for a date range."
      />

      <div className="space-y-3 rounded-lg border bg-card p-4">
        <div>
          <h4 className="text-sm font-semibold">Resolve preview</h4>
          <p className="text-xs text-muted-foreground">
            See which shift applies to an employee on a date, and which assignment wins.
          </p>
        </div>
        <div className="flex flex-wrap items-end gap-3">
          <div className="min-w-52 flex-1 space-y-1.5">
            <Label htmlFor="resolve-employee">Employee</Label>
            {previewEmployees.length > 0 ? (
              <Select value={previewEmployeeId} onValueChange={setPreviewEmployeeId}>
                <SelectTrigger id="resolve-employee" className="w-full">
                  <SelectValue placeholder="Choose an employee" />
                </SelectTrigger>
                <SelectContent>
                  {previewEmployees.map((e) => (
                    <SelectItem key={e.id} value={e.id}>
                      {e.name} ({e.employeeCode})
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            ) : (
              <Input
                id="resolve-employee"
                value={previewEmployeeId}
                onChange={(e) => setPreviewEmployeeId(e.target.value)}
                placeholder="Employee ID"
              />
            )}
            {employeesIsError && (
              <p className="text-xs text-muted-foreground">Couldn't load employees — enter an employee ID.</p>
            )}
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="resolve-date">Date</Label>
            <Input
              id="resolve-date"
              type="date"
              value={previewDate}
              onChange={(e) => setPreviewDate(e.target.value)}
              className="h-9 w-40 bg-card max-sm:min-h-11"
            />
          </div>
          <MutButton
            loading={resolvePreview.isPending}
            disabled={!previewEmployeeId.trim() || !previewDate}
            onClick={() =>
              resolvePreview.mutate({ employeeId: previewEmployeeId.trim(), date: previewDate })
            }
          >
            Resolve
          </MutButton>
        </div>
        {resolution && (
          <div className="rounded-md border bg-muted/40 px-3 py-2 text-sm">
            <span className="font-medium">
              {resolution.shift.name} ({resolution.shift.startTime}–{resolution.shift.endTime})
            </span>
            <span className="text-muted-foreground">
              {" "}· via <span className="font-medium text-foreground">{resolution.source}</span>
              {resolution.assignmentId ? ` · assignment ${resolution.assignmentId}` : ""}
            </span>
          </div>
        )}
      </div>

      <ShiftAssignmentDialog open={createOpen} onOpenChange={setCreateOpen} shifts={shifts} />

      <ConfirmDialog
        open={!!deleting}
        onOpenChange={(open) => !open && setDeleting(null)}
        title="Delete this assignment?"
        description="The shift it maps will no longer resolve from this row. This cannot be undone."
        confirmLabel="Delete assignment"
        destructive
        onConfirm={async () => {
          if (deleting) await remove.mutateAsync(deleting.id);
        }}
      />
    </div>
  );
}
