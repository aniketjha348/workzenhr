"use client";

// Attendance — "Shifts" tab, effective-dated assignments section (V13,
// attendance:manage_shifts): create/list/delete assignment rows plus a
// resolve preview (employee + date → shift and winning source).

import { useCallback, useMemo, useState } from "react";
import { Plus, Trash2 } from "lucide-react";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { useEmployeeOptions } from "@/modules/employees/ui/use-employee-options";
import type { EffectiveShiftAssignmentDTO, ShiftRow } from "@/modules/attendance/types";
import {
  useDeleteShiftAssignment,
  useResolveShiftAssignment,
  useShiftAssignments,
} from "@/modules/attendance/services/att-queries";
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
import { ASSIGNMENT_SOURCE_TYPE_OPTIONS } from "./attendance-shifts-shared";
import { ShiftAssignmentDialog } from "./ShiftAssignmentDialog";

const EMPTY_ASSIGNMENT_ROWS: EffectiveShiftAssignmentDTO[] = [];
const assignmentRowKey = (r: EffectiveShiftAssignmentDTO) => r.id;

export function ShiftAssignmentsSection({ shifts }: { shifts: ShiftRow[] }) {
  // G1 defence-in-depth: mirror the Shifts page gate inside the section.
  const canManage = hasPerm(usePermissions(), "attendance:manage_shifts");
  const [createOpen, setCreateOpen] = useState(false);
  const [deleting, setDeleting] = useState<EffectiveShiftAssignmentDTO | null>(null);
  const [page, setPage] = useState(1);
  // History filters (server-side; the list endpoint owns sourceType/sourceId/shiftId).
  const [sourceTypeFilter, setSourceTypeFilter] = useState("ALL");
  const [sourceIdFilter, setSourceIdFilter] = useState("");
  const [shiftFilter, setShiftFilter] = useState("ALL");

  // Resolve-preview form (employee + date).
  const [previewEmployeeId, setPreviewEmployeeId] = useState("");
  const [previewDate, setPreviewDate] = useState(todayStr());

  const { data: employeeOptions, isError: employeesIsError } = useEmployeeOptions({ status: "ACTIVE" });

  const { data, isLoading, isError, refetch } = useShiftAssignments({
    page,
    ...(sourceTypeFilter !== "ALL" ? { sourceType: sourceTypeFilter } : {}),
    ...(sourceIdFilter.trim() ? { sourceId: sourceIdFilter.trim() } : {}),
    ...(shiftFilter !== "ALL" ? { shiftId: shiftFilter } : {}),
  });
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const remove = useDeleteShiftAssignment({ onSuccess: () => setDeleting(null) });
  const resolvePreview = useResolveShiftAssignment();

  const shiftNameById = useMemo(() => {
    const map = new Map<string, string>();
    for (const s of shifts) map.set(s.id, s.name);
    return map;
  }, [shifts]);

  const employeeNameById = useMemo(() => {
    const map = new Map<string, string>();
    for (const e of employeeOptions ?? []) map.set(e.id, e.name);
    return map;
  }, [employeeOptions]);

  const columns = useMemo<Column<EffectiveShiftAssignmentDTO>[]>(
    () => [
      {
        key: "source",
        header: "Applies to",
        render: (r) => (
          <div className="min-w-0">
            <Badge variant="outline" className="font-medium">{r.sourceType}</Badge>
            <p className="mt-1 truncate text-xs text-muted-foreground">
              {r.sourceType === "EMPLOYEE"
                ? employeeNameById.get(r.sourceId) ?? r.sourceId
                : r.sourceId}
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
    [shiftNameById, employeeNameById, canManage],
  );

  const resolution = resolvePreview.data?.resolution ?? null;
  const previewEmployees = employeeOptions ?? [];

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

      <div className="flex flex-wrap items-end gap-3">
        <div className="space-y-1">
          <Label htmlFor="assignment-filter-source" className="text-xs text-muted-foreground">Applies to</Label>
          <Select
            value={sourceTypeFilter}
            onValueChange={(v) => {
              setSourceTypeFilter(v);
              setPage(1);
            }}
          >
            <SelectTrigger id="assignment-filter-source" className="h-8 w-40 bg-card">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">All sources</SelectItem>
              {ASSIGNMENT_SOURCE_TYPE_OPTIONS.map((o) => (
                <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="space-y-1">
          <Label htmlFor="assignment-filter-source-id" className="text-xs text-muted-foreground">Source id</Label>
          <Input
            id="assignment-filter-source-id"
            value={sourceIdFilter}
            onChange={(e) => {
              setSourceIdFilter(e.target.value);
              setPage(1);
            }}
            placeholder="Filter by source id"
            className="h-8 w-48 bg-card"
          />
        </div>
        <div className="space-y-1">
          <Label htmlFor="assignment-filter-shift" className="text-xs text-muted-foreground">Shift</Label>
          <Select
            value={shiftFilter}
            onValueChange={(v) => {
              setShiftFilter(v);
              setPage(1);
            }}
          >
            <SelectTrigger id="assignment-filter-shift" className="h-8 w-40 bg-card">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">All shifts</SelectItem>
              {shifts.map((s) => (
                <SelectItem key={s.id} value={s.id}>{s.name}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        {(sourceTypeFilter !== "ALL" || sourceIdFilter.trim() || shiftFilter !== "ALL") && (
          <Button
            type="button"
            variant="ghost"
            size="sm"
            className="h-8"
            onClick={() => {
              setSourceTypeFilter("ALL");
              setSourceIdFilter("");
              setShiftFilter("ALL");
              setPage(1);
            }}
          >
            Clear filters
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
