"use client";

// Leave — blackout dates (V16, leave:manage_types writes). Rendered under the
// leave-types table (the leave settings area). A blackout blocks requests
// overlapping its range — for one leave type, or every type when no type is
// selected (leaveTypeId null on the wire). Server validation/rejection is
// authoritative; this section only manages the rows.

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus, Trash2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { ListResponse } from "@/shared/types/common.types";
import { fmtDate } from "@/shared/utils/format";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import type { LeaveBlackoutDTO, LeaveTypeRow } from "@/modules/leave/types";

const EMPTY_BLACKOUT_ROWS: LeaveBlackoutDTO[] = [];
const blackoutRowKey = (b: LeaveBlackoutDTO) => b.id;
// Radix Select cannot hold an empty-string value; "all" means no type filter.
const ALL_TYPES = "all";

export function LeaveBlackoutsSection() {
  const qc = useQueryClient();
  const [leaveTypeId, setLeaveTypeId] = useState("");
  const [dateFrom, setDateFrom] = useState("");
  const [dateTo, setDateTo] = useState("");
  const [reason, setReason] = useState("");
  const [deleting, setDeleting] = useState<LeaveBlackoutDTO | null>(null);

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ["leave", "blackouts"],
    // Bare-array payload (unlike the {rows} list responses elsewhere).
    // Normalise both shapes: the assumed unwrapped `data` array, and the raw
    // backend ApiResponse envelope ({success, data: [...]}) if it reaches
    // the client unmodified.
    queryFn: async () => {
      const res = await api.get<LeaveBlackoutDTO[] | { data: LeaveBlackoutDTO[] }>(
        "/api/v1/tenant/leave/blackouts"
      );
      return Array.isArray(res) ? res : (res?.data ?? []);
    },
  });
  const rows = data ?? EMPTY_BLACKOUT_ROWS;

  const { data: typesData, isLoading: typesLoading, isError: typesIsError } = useQuery({
    queryKey: ["leave", "types"],
    queryFn: () => api.get<ListResponse<LeaveTypeRow>>("/api/v1/tenant/leave/types"),
  });
  const typeRows = useMemo(() => typesData?.rows ?? [], [typesData]);
  const typeNameById = useMemo(
    () => new Map(typeRows.map((t) => [t.id, t.name])),
    [typeRows]
  );

  const valid = !!dateFrom && !!dateTo && dateFrom <= dateTo && reason.trim().length > 0;

  const create = useMutation({
    mutationFn: () =>
      api.post("/api/v1/tenant/leave/blackouts", {
        leaveTypeId: leaveTypeId || null,
        dateFrom,
        dateTo,
        reason: reason.trim(),
      }),
    onSuccess: () => {
      toast.success("Blackout added — overlapping leave requests will be rejected.");
      setLeaveTypeId("");
      setDateFrom("");
      setDateTo("");
      setReason("");
      qc.invalidateQueries({ queryKey: ["leave"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const remove = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/tenant/leave/blackouts/${id}`),
    onSuccess: () => {
      toast.success("Blackout deleted.");
      setDeleting(null);
      qc.invalidateQueries({ queryKey: ["leave"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const columns = useMemo<Column<LeaveBlackoutDTO>[]>(
    () => [
      {
        key: "scope",
        header: "Applies to",
        render: (b) =>
          b.leaveTypeId ? (
            <span className="font-medium">{typeNameById.get(b.leaveTypeId) ?? b.leaveTypeId}</span>
          ) : (
            <Badge variant="outline" className="text-xs">All types</Badge>
          ),
      },
      {
        key: "dates",
        header: "Dates",
        render: (b) => (
          <span className="whitespace-nowrap">
            {fmtDate(b.dateFrom)}
            {b.dateFrom !== b.dateTo && <> – {fmtDate(b.dateTo)}</>}
          </span>
        ),
      },
      {
        key: "reason",
        header: "Reason",
        render: (b) => <span className="line-clamp-1 max-w-72 text-muted-foreground">{b.reason}</span>,
      },
      {
        key: "actions",
        header: "",
        className: "w-16 text-right",
        render: (b) => (
          <Button
            variant="ghost"
            size="icon"
            className="h-8 w-8 text-danger hover:text-danger dark:text-danger"
            aria-label={`Delete blackout ${fmtDate(b.dateFrom)}`}
            onClick={() => setDeleting(b)}
          >
            <Trash2 className="h-4 w-4" />
          </Button>
        ),
      },
    ],
    [typeNameById, setDeleting]
  );

  return (
    <div className="space-y-3 border-t pt-4">
      <div>
        <h3 className="text-sm font-semibold">Blackout dates</h3>
        <p className="text-xs text-muted-foreground">
          Leave requests overlapping a blackout are rejected. Pick a type to restrict only it,
          or leave “All types” to block every type.
        </p>
      </div>

      <div className="grid gap-3 rounded-lg border bg-card p-3 shadow-xs sm:grid-cols-2 xl:grid-cols-5">
        <div className="space-y-1.5">
          <Label id="blackout-type-label">Leave type</Label>
          <Select value={leaveTypeId || ALL_TYPES} onValueChange={(v) => setLeaveTypeId(v === ALL_TYPES ? "" : v)}>
            <SelectTrigger id="blackout-type" aria-labelledby="blackout-type-label" className="w-full">
              <SelectValue placeholder="All types" />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ALL_TYPES}>All types</SelectItem>
              {typeRows.map((t) => (
                <SelectItem key={t.id} value={t.id}>{t.name}</SelectItem>
              ))}
            </SelectContent>
          </Select>
          {(typesIsError || (!typesLoading && typeRows.length === 0)) && (
            <p className="text-xs text-muted-foreground">Leave types unavailable — blackouts created now will apply to all types.</p>
          )}
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="blackout-from">From</Label>
          <Input id="blackout-from" type="date" value={dateFrom} onChange={(e) => setDateFrom(e.target.value)} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="blackout-to">To</Label>
          <Input
            id="blackout-to"
            type="date"
            value={dateTo}
            min={dateFrom || undefined}
            onChange={(e) => setDateTo(e.target.value)}
          />
        </div>
        <div className="space-y-1.5 xl:col-span-1">
          <Label htmlFor="blackout-reason">Reason</Label>
          <Input
            id="blackout-reason"
            value={reason}
            maxLength={300}
            onChange={(e) => setReason(e.target.value)}
            placeholder="e.g. Peak release week — no leave"
          />
        </div>
        <div className="flex items-end">
          <Button
            className="w-full xl:w-auto"
            disabled={!valid || create.isPending}
            onClick={() => create.mutate()}
          >
            <Plus className="mr-1.5 h-4 w-4" /> Add blackout
          </Button>
        </div>
      </div>

      <DataTable
        columns={columns}
        rows={rows}
        loading={isLoading}
        error={isError}
        onRetry={handleRetry}
        rowKey={blackoutRowKey}
        compact
        emptyTitle="No blackout dates"
        emptyDescription="Add a blackout above to block leave over specific dates."
      />

      <ConfirmDialog
        open={!!deleting}
        onOpenChange={(open) => !open && setDeleting(null)}
        title="Delete this blackout?"
        description={
          deleting
            ? `${deleting.leaveTypeId ? (typeNameById.get(deleting.leaveTypeId) ?? "Selected type") : "All types"}, ${fmtDate(deleting.dateFrom)} – ${fmtDate(deleting.dateTo)} (${deleting.reason}). Employees can apply for leave over these dates again.`
            : ""
        }
        confirmLabel="Delete blackout"
        destructive
        onConfirm={async () => {
          if (deleting) await remove.mutateAsync(deleting.id);
        }}
      />
    </div>
  );
}
