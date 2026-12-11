"use client";

// Attendance — "Shift swaps" tab (V13). The list endpoint self-scopes to
// requests where the caller is requester or target, unless they hold
// attendance:manage_shifts / attendance:read_all (then the whole queue).
// Deciding (approve/reject with a review note) is manage_shifts-gated,
// mirroring the Corrections tab; neither party may decide their own swap.

import { useCallback, useMemo, useState } from "react";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { ArrowLeftRight, Check, X } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import type { ListResponse } from "@/shared/types/common.types";
import type { ShiftRow, ShiftSwapDTO } from "@/modules/attendance/types";
import { fmtDate, timeAgo } from "@/shared/utils/format";
import { EmptyState } from "@/components/shared/EmptyState";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { cn } from "@/shared/utils/cn";
import { ShiftSwapDialog } from "./ShiftSwapDialog";
import type { ShiftsResponse } from "./attendance-shifts-shared";

const STATUS_OPTIONS = [
  { value: "PENDING", label: "Pending" },
  { value: "APPROVED", label: "Approved" },
  { value: "REJECTED", label: "Rejected" },
];

export function ShiftSwapsTab() {
  const permissions = usePermissions();
  const qc = useQueryClient();
  const canManage = hasPerm(permissions, "attendance:manage_shifts");
  const canSeeEmployees = hasPerm(permissions, "employees:read");
  const myEmployeeId = useTenantSession()?.user.employeeId ?? null;

  const [status, setStatus] = useState("ALL");
  const [page, setPage] = useState(1);
  const [createOpen, setCreateOpen] = useState(false);
  const [notes, setNotes] = useState<Record<string, string>>({});

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ["att", "shift-swaps", status, page],
    queryFn: () => {
      const params = new URLSearchParams({ page: String(page), pageSize: "15" });
      if (status !== "ALL") params.set("status", status);
      return api.get<ListResponse<ShiftSwapDTO>>(
        `/api/v1/tenant/attendance/shift-swaps?${params.toString()}`
      );
    },
    placeholderData: keepPreviousData,
  });
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  // Same cache key/payload as the Shifts tab — used only to name requested shifts.
  const { data: shiftsData, isError: shiftsIsError } = useQuery({
    queryKey: ["att", "shifts"],
    queryFn: () => api.get<ShiftsResponse>("/api/v1/tenant/attendance/shifts"),
    staleTime: 5 * 60_000,
  });
  const shifts = useMemo<ShiftRow[]>(() => shiftsData?.rows ?? [], [shiftsData]);

  // Employee names when the caller may read the picker list; ids otherwise.
  const { data: employeeOptions, isError: employeesIsError } = useQuery({
    queryKey: ["att", "shift-swaps", "employees"],
    queryFn: () =>
      api.get<{ rows: EmployeeOptionDTO[] }>("/api/v1/tenant/employees/options?limit=200"),
    enabled: canSeeEmployees,
    staleTime: 5 * 60_000,
  });

  const employeeNameById = useMemo(() => {
    const map = new Map<string, string>();
    for (const e of employeeOptions?.rows ?? []) map.set(e.id, `${e.name} (${e.employeeCode})`);
    return map;
  }, [employeeOptions]);

  const shiftNameById = useMemo(() => {
    const map = new Map<string, string>();
    for (const s of shifts) map.set(s.id, s.name);
    return map;
  }, [shifts]);

  const employeeLabel = (id: string | null) =>
    id ? (employeeNameById.get(id) ?? id) : null;

  const decide = useMutation({
    mutationFn: ({ id, action }: { id: string; action: "approve" | "reject" }) =>
      api.patch(`/api/v1/tenant/attendance/shift-swaps/${id}`, {
        action,
        note: notes[id]?.trim() || undefined,
      }),
    onSuccess: (_data, vars) => {
      toast.success(vars.action === "approve" ? "Shift swap approved." : "Shift swap rejected.");
      setNotes((n) => {
        const next = { ...n };
        delete next[vars.id];
        return next;
      });
      qc.invalidateQueries({ queryKey: ["att", "shift-swaps"] });
      qc.invalidateQueries({ queryKey: ["att", "shift-assignments"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const rows = data?.rows ?? [];

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <FilterSelect
          label="Status"
          value={status}
          onChange={(v) => {
            setStatus(v);
            setPage(1);
          }}
          options={STATUS_OPTIONS}
          placeholder="All statuses"
        />
        <Button onClick={() => setCreateOpen(true)}>Request swap</Button>
      </div>

      {(shiftsIsError || employeesIsError) && (
        <p className="text-xs text-muted-foreground">Couldn't load employee or shift names — showing IDs.</p>
      )}

      {isLoading ? (
        <div className="space-y-3">
          {Array.from({ length: 3 }).map((_, i) => (
            <div key={i} className="h-28 animate-pulse rounded-lg border bg-muted/30" />
          ))}
        </div>
      ) : isError ? (
        <InlineErrorMessage message="Couldn't load shift swap requests." onRetry={handleRetry} />
      ) : rows.length === 0 ? (
        <EmptyState
          icon={ArrowLeftRight}
          title="No shift swap requests"
          description={
            status === "ALL"
              ? "Requests appear when an employee asks to swap a shift."
              : "No requests match this filter."
          }
        />
      ) : (
        <>
          <div className="space-y-3">
            {rows.map((s) => {
              const canDecide =
                canManage &&
                s.status === "PENDING" &&
                myEmployeeId !== s.requesterEmployeeId &&
                myEmployeeId !== s.targetEmployeeId;
              return (
                <div
                  key={s.id}
                  className={cn(
                    "rounded-lg border bg-card p-4 shadow-xs",
                    s.status === "PENDING" && "border-warning/30 dark:border-warning/30"
                  )}
                >
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div>
                      <p className="text-sm font-medium">
                        {employeeLabel(s.requesterEmployeeId)}
                        {s.targetEmployeeId
                          ? ` → ${employeeLabel(s.targetEmployeeId)}`
                          : s.requestedShiftId
                            ? ` → ${shiftNameById.get(s.requestedShiftId) ?? "requested shift"}`
                            : ""}
                      </p>
                      <p className="text-xs text-muted-foreground">
                        Swap date {fmtDate(s.swapDate)} · requested {timeAgo(s.createdAt)}
                      </p>
                    </div>
                    <div className="flex items-center gap-2">
                      <StatusBadge value={s.status} />
                      {s.decidedAt && (
                        <span className="text-xs text-muted-foreground">
                          decided {timeAgo(s.decidedAt)}
                        </span>
                      )}
                    </div>
                  </div>

                  {s.reason && (
                    <p className="mt-2.5 text-sm text-muted-foreground">
                      <span className="font-medium text-foreground">Reason:</span> {s.reason}
                    </p>
                  )}

                  {s.reviewNote && (
                    <p className="mt-1.5 text-xs text-muted-foreground">
                      <span className="font-medium">Review note:</span> {s.reviewNote}
                    </p>
                  )}

                  {canDecide && (
                    <div className="mt-3 flex flex-wrap items-center gap-2">
                      <Input
                        value={notes[s.id] ?? ""}
                        onChange={(e) => setNotes((n) => ({ ...n, [s.id]: e.target.value }))}
                        placeholder="Optional review note"
                        aria-label="Review note"
                        className="h-8 w-full max-w-xs bg-card text-sm max-sm:min-h-11"
                      />
                      <MutButton
                        size="sm"
                        loading={decide.isPending && decide.variables?.id === s.id && decide.variables?.action === "approve"}
                        onClick={() => decide.mutate({ id: s.id, action: "approve" })}
                      >
                        <Check className="mr-1 h-3.5 w-3.5" /> Approve
                      </MutButton>
                      <MutButton
                        size="sm"
                        variant="outline"
                        className="text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
                        loading={decide.isPending && decide.variables?.id === s.id && decide.variables?.action === "reject"}
                        onClick={() => decide.mutate({ id: s.id, action: "reject" })}
                      >
                        <X className="mr-1 h-3.5 w-3.5" /> Reject
                      </MutButton>
                    </div>
                  )}
                </div>
              );
            })}
          </div>

          {data && data.total > data.pageSize && (
            <div className="flex items-center justify-between px-1 text-sm text-muted-foreground">
              <span>{data.total} requests</span>
              <div className="flex items-center gap-2">
                <Button variant="outline" size="sm" disabled={page <= 1} onClick={() => setPage((p) => p - 1)}>
                  Previous
                </Button>
                <span className="tabular-nums">
                  Page {page} of {Math.max(1, Math.ceil(data.total / data.pageSize))}
                </span>
                <Button
                  variant="outline"
                  size="sm"
                  disabled={page >= Math.ceil(data.total / data.pageSize)}
                  onClick={() => setPage((p) => p + 1)}
                >
                  Next
                </Button>
              </div>
            </div>
          )}
        </>
      )}

      <ShiftSwapDialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        shifts={shifts}
        myEmployeeId={myEmployeeId}
      />
    </div>
  );
}
