"use client";

// Leave — "Approvals" tab (leave:approve). Pending queue as cards with
// Approve / Reject (note optional) plus a reviewed history table.

import { useCallback, useState } from "react";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Check, X } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { ListResponse } from "@/shared/types/common.types";
import type { LeaveRequestDTO } from "@/modules/leave/types";
import { fmtDate, timeAgo } from "@/shared/utils/format";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { LeaveTypeChip } from "./LeaveTypeChip";
import { formatLeaveDays, leaveDaysLabel } from "./leave-format";
import { ReviewDialog } from "./LeaveReviewDialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";

// Tier A: captures nothing from the component — renders reference only
// module imports (UserAvatar, LeaveTypeChip, fmtDate, StatusBadge, timeAgo).
const HISTORY_COLUMNS: Column<LeaveRequestDTO>[] = [
  {
    key: "employee",
    header: "Employee",
    render: (r) => (
      <div className="flex items-center gap-2.5">
        <UserAvatar name={r.employeeName} className="h-7 w-7" />
        <div className="min-w-0">
          <p className="truncate font-medium">{r.employeeName}</p>
          <p className="text-xs text-muted-foreground">{r.employeeCode}</p>
        </div>
      </div>
    ),
  },
  { key: "type", header: "Type", render: (r) => <LeaveTypeChip name={r.leaveTypeName} colorKey={r.colorKey} /> },
  {
    key: "dates",
    header: "Dates",
    render: (r) => (
      <span className="whitespace-nowrap">
        {fmtDate(r.startDate)}
        {r.startDate !== r.endDate && <> – {fmtDate(r.endDate)}</>}
      </span>
    ),
  },
  { key: "days", header: "Days", render: (r) => <span className="tabular-nums">{formatLeaveDays(r.days)}</span> },
  { key: "status", header: "Status", render: (r) => <StatusBadge value={r.status} /> },
  { key: "reviewer", header: "Reviewer", render: (r) => <span className="text-muted-foreground">{r.reviewerEmail ?? "—"}</span> },
  {
    key: "note",
    header: "Note",
    render: (r) => (r.reviewNote ? <span className="line-clamp-1 max-w-44 text-muted-foreground">{r.reviewNote}</span> : <span className="text-muted-foreground">—</span>),
  },
  { key: "reviewedAt", header: "Reviewed", render: (r) => (r.reviewedAt ? timeAgo(r.reviewedAt) : "—") },
];

const EMPTY_LEAVE_ROWS: LeaveRequestDTO[] = [];
const leaveRowKey = (r: LeaveRequestDTO) => r.id;

export function LeaveApprovalsTab() {
  const qc = useQueryClient();
  const [review, setReview] = useState<{ action: "approve" | "reject"; request: LeaveRequestDTO } | null>(null);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [bulkAction, setBulkAction] = useState<"approve" | "reject" | null>(null);
  const [bulkNote, setBulkNote] = useState("");
  const [historyStatus, setHistoryStatus] = useState("ALL");

  const { data: pending, isLoading: pendingLoading, isError: pendingIsError, error: pendingError, refetch: refetchPending } = useQuery({
    queryKey: ["leave", "requests", "all", "PENDING"],
    queryFn: () =>
      api.get<ListResponse<LeaveRequestDTO>>("/api/v1/tenant/leave/requests?scope=all&status=PENDING&pageSize=50"),
  });

  const historyQuery = new URLSearchParams({ scope: "all", page: "1", pageSize: "50" });
  if (historyStatus !== "ALL") historyQuery.set("status", historyStatus);
  const { data: history, isLoading: historyLoading, isError: historyError, refetch: refetchHistory } = useQuery({
    queryKey: ["leave", "requests", "all", historyStatus],
    queryFn: () => api.get<ListResponse<LeaveRequestDTO>>(`/api/v1/tenant/leave/requests?${historyQuery.toString()}`),
    placeholderData: keepPreviousData,
  });

  const act = useMutation({
    mutationFn: ({ id, action, note }: { id: string; action: string; note?: string }) =>
      api.patch<{ pendingApproval?: boolean }>(`/api/v1/tenant/leave/requests/${id}`, { action, note }),
    onSuccess: (data, vars) => {
      toast.success(
        data?.pendingApproval
          ? "Approval recorded — moved to the next level."
          : vars.action === "approve"
            ? "Leave approved — balance updated."
            : "Leave rejected."
      );
      setReview(null);
      qc.invalidateQueries({ queryKey: ["leave"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const pendingRows = pending?.rows ?? EMPTY_LEAVE_ROWS;
  const selectedPending = pendingRows.filter((r) => selected.has(r.id));
  const allSelected = pendingRows.length > 0 && selectedPending.length === pendingRows.length;
  const toggleSelected = (id: string) =>
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });

  // Bulk decisions run per request (each has its own chain/balance), then the
  // outcomes are summarised. One failure never blocks the rest.
  const bulkAct = useMutation({
    mutationFn: async (action: "approve" | "reject") => {
      const ids = selectedPending.map((r) => r.id);
      const note = bulkNote.trim() || undefined;
      const results = await Promise.allSettled(
        ids.map((id) => api.patch<{ pendingApproval?: boolean }>(`/api/v1/tenant/leave/requests/${id}`, { action, note }))
      );
      const failed = results.filter((r) => r.status === "rejected").length;
      const moved = results.filter((r) => r.status === "fulfilled" && r.value?.pendingApproval).length;
      return { action, total: ids.length, failed, moved, done: ids.length - failed - moved };
    },
    onSuccess: ({ action, done, moved, failed }) => {
      toast.success(
        `${done} ${action === "approve" ? "approved" : "rejected"}` +
          (moved ? `, ${moved} moved to the next approval level` : "") +
          (failed ? `, ${failed} failed` : "") +
          "."
      );
      setSelected(new Set());
      setBulkAction(null);
      setBulkNote("");
      qc.invalidateQueries({ queryKey: ["leave"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const handleRetry = useCallback(() => {
    void refetchHistory();
  }, [refetchHistory]);
  const handleRetryPending = useCallback(() => {
    void refetchPending();
  }, [refetchPending]);

  return (
    <div className="space-y-6">
      <div className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-sm font-semibold">Pending approval ({pending?.total ?? 0})</h2>
          {pendingRows.length > 0 && (
            <div className="flex flex-wrap items-center gap-2">
              <label className="flex items-center gap-1.5 text-xs text-muted-foreground">
                <input
                  type="checkbox"
                  className="h-4 w-4 accent-primary focus-visible:outline-2 focus-visible:outline-offset-2"
                  checked={allSelected}
                  onChange={() => setSelected(allSelected ? new Set() : new Set(pendingRows.map((r) => r.id)))}
                />
                Select all
              </label>
              {selectedPending.length > 0 && (
                <>
                  <Input
                    value={bulkNote}
                    onChange={(e) => setBulkNote(e.target.value)}
                    placeholder="Shared note (optional)"
                    aria-label="Bulk review note"
                    className="h-8 w-40 bg-card text-xs"
                  />
                  <Button size="sm" onClick={() => setBulkAction("approve")}>
                    <Check className="mr-1 h-3.5 w-3.5" /> Approve {selectedPending.length}
                  </Button>
                  <Button size="sm" variant="outline" onClick={() => setBulkAction("reject")}>
                    <X className="mr-1 h-3.5 w-3.5" /> Reject {selectedPending.length}
                  </Button>
                  <Button size="sm" variant="ghost" onClick={() => setSelected(new Set())}>
                    Clear
                  </Button>
                </>
              )}
            </div>
          )}
        </div>
        {pendingLoading ? (
          <div className="space-y-3">
            {Array.from({ length: 2 }).map((_, i) => (
              <div key={i} className="h-24 animate-pulse rounded-lg border bg-muted/30" />
            ))}
          </div>
        ) : pendingIsError ? (
          <InlineErrorMessage message={pendingError?.message ?? "Couldn't load pending leave requests."} error={pendingError} onRetry={handleRetryPending} />
        ) : pendingRows.length === 0 ? (
          <EmptyState title="Queue is clear" description="Pending leave requests from across the workspace appear here." />
        ) : (
          <div className="space-y-3">
            {pendingRows.map((r) => (
              <div key={r.id} className="rounded-lg border border-warning/30 bg-card p-4 shadow-xs dark:border-warning/30">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <label className="-m-2 flex cursor-pointer items-center gap-3 p-2">
                    <input
                      type="checkbox"
                      className="h-4 w-4 shrink-0 accent-primary focus-visible:outline-2 focus-visible:outline-offset-2"
                      checked={selected.has(r.id)}
                      onChange={() => toggleSelected(r.id)}
                      aria-label={`Select ${r.employeeName}'s leave request`}
                    />
                    <UserAvatar name={r.employeeName} />
                    <div>
                      <p className="text-sm font-medium">
                        {r.employeeName} <span className="font-normal text-muted-foreground">· {r.employeeCode}</span>
                      </p>
                      <p className="mt-0.5 text-xs text-muted-foreground">
                        <LeaveTypeChip name={r.leaveTypeName} colorKey={r.colorKey} className="mr-2" />
                        {fmtDate(r.startDate)}
                        {r.startDate !== r.endDate && <> – {fmtDate(r.endDate)}</>} · {leaveDaysLabel(r.days)} · applied {timeAgo(r.createdAt)}
                      </p>
                    </div>
                  </label>
                  <div className="flex gap-2">
                    <Button size="sm" onClick={() => setReview({ action: "approve", request: r })}>
                      <Check className="mr-1 h-3.5 w-3.5" /> Approve
                    </Button>
                    <Button
                      size="sm"
                      variant="outline"
                      className="text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
                      onClick={() => setReview({ action: "reject", request: r })}
                    >
                      <X className="mr-1 h-3.5 w-3.5" /> Reject
                    </Button>
                  </div>
                </div>
                <p className="mt-2.5 text-sm text-muted-foreground">
                  <span className="font-medium text-foreground">Reason:</span> {r.reason}
                </p>
              </div>
            ))}
          </div>
        )}
      </div>

      <div className="space-y-3">
        <div className="flex flex-wrap items-end justify-between gap-3">
          <h2 className="text-sm font-semibold">History</h2>
          <FilterSelect
            value={historyStatus}
            onChange={setHistoryStatus}
            options={[
              { value: "APPROVED", label: "Approved" },
              { value: "REJECTED", label: "Rejected" },
              { value: "CANCELLED", label: "Cancelled" },
              { value: "PENDING", label: "Pending" },
            ]}
            placeholder="All statuses"
          />
        </div>
        <DataTable
          columns={HISTORY_COLUMNS}
          rows={history?.rows ?? EMPTY_LEAVE_ROWS}
          loading={historyLoading}
          error={historyError}
          onRetry={handleRetry}
          rowKey={leaveRowKey}
          compact
          emptyTitle="No requests match this filter"
        />
      </div>

      <ReviewDialog
        review={review}
        loading={act.isPending}
        onClose={() => setReview(null)}
        onConfirm={(note) => review && act.mutate({ id: review.request.id, action: review.action, note })}
      />

      <ConfirmDialog
        open={bulkAction !== null}
        onOpenChange={(open) => !open && setBulkAction(null)}
        title={
          bulkAction === "approve"
            ? `Approve ${selectedPending.length} leave request(s)?`
            : `Reject ${selectedPending.length} leave request(s)?`
        }
        description="Each request is decided independently. Requests with a multi-level approval chain move to the next approver instead of being finalised."
        confirmLabel={bulkAction === "approve" ? "Approve all" : "Reject all"}
        destructive={bulkAction === "reject"}
        onConfirm={async () => {
          if (bulkAction) await bulkAct.mutateAsync(bulkAction);
        }}
      />
    </div>
  );
}
