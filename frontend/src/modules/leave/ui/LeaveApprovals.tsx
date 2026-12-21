"use client";

// Leave — "Approvals" tab (leave:approve). Pending queue as cards with
// Approve / Reject (note optional) plus a reviewed history table.

import { useCallback, useState } from "react";
import { Check, ClipboardCheck, History, ListChecks, Users, X } from "lucide-react";
import type { LeaveRequestDTO } from "@/modules/leave/types";
import { fmtDate, timeAgo } from "@/shared/utils/format";
import {
  useBulkReviewLeaveRequests,
  useLeaveHistory,
  useLeavePreview,
  usePendingLeaveApprovals,
  useReviewLeaveRequest,
} from "@/modules/leave/services/leave-queries";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MetricCard } from "@/components/shared/MetricCard";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { LeaveTypeChip } from "./LeaveTypeChip";
import { formatLeaveDays, leaveDaysLabel } from "./leave-format";
import { ReviewDialog } from "./LeaveReviewDialog";
import { ReviewNoteDialog } from "@/components/shared/ReviewNoteDialog";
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
  const [review, setReview] = useState<{ action: "approve" | "reject"; request: LeaveRequestDTO } | null>(null);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [bulkAction, setBulkAction] = useState<"approve" | "reject" | null>(null);
  const [bulkNote, setBulkNote] = useState("");
  const [historyStatus, setHistoryStatus] = useState("ALL");

  const { data: pending, isLoading: pendingLoading, isError: pendingIsError, error: pendingError, refetch: refetchPending } = usePendingLeaveApprovals();
  const { data: history, isLoading: historyLoading, isError: historyError, refetch: refetchHistory } = useLeaveHistory(historyStatus);

  const act = useReviewLeaveRequest({ onSuccess: () => setReview(null) });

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
  const bulkAct = useBulkReviewLeaveRequests({
    onSuccess: () => {
      setSelected(new Set());
      setBulkAction(null);
      setBulkNote("");
    },
  });

  const handleRetry = useCallback(() => {
    void refetchHistory();
  }, [refetchHistory]);
  const handleRetryPending = useCallback(() => {
    void refetchPending();
  }, [refetchPending]);

  return (
    <div className="space-y-6">
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
        <MetricCard
          label="Pending approvals"
          value={pending?.total ?? 0}
          icon={ClipboardCheck}
          iconColor="text-primary-strong"
          iconBgColor="bg-primary/10"
          description="Requests awaiting decision"
        />
        <MetricCard
          label="Selected"
          value={selectedPending.length}
          icon={ListChecks}
          iconColor="text-info"
          iconBgColor="bg-info-subtle"
          description="Ready for bulk review"
        />
        <MetricCard
          label="Reviewed requests"
          value={history?.total ?? 0}
          icon={History}
          iconColor="text-success"
          iconBgColor="bg-success-subtle"
          description="In the current history filter"
        />
      </div>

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
                <TeamAvailability request={r} />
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
        open={bulkAction === "approve" || (bulkAction === "reject" && bulkNote.trim().length > 0)}
        onOpenChange={(open) => !open && setBulkAction(null)}
        title={
          bulkAction === "approve"
            ? `Approve ${selectedPending.length} leave request(s)?`
            : `Reject ${selectedPending.length} leave request(s)?`
        }
        description={
          bulkAction === "reject"
            ? `Reason: "${bulkNote.trim()}". Each request is decided independently; requests on a multi-level chain move to the next approver.`
            : "Each request is decided independently. Requests with a multi-level approval chain move to the next approver instead of being finalised."
        }
        confirmLabel={bulkAction === "approve" ? "Approve all" : "Reject all"}
        destructive={bulkAction === "reject"}
        onConfirm={async () => {
          if (bulkAction) {
            await bulkAct.mutateAsync({
              ids: selectedPending.map((r) => r.id),
              action: bulkAction,
              note: bulkNote.trim() || undefined,
            });
          }
        }}
      />

      <ReviewNoteDialog
        open={bulkAction === "reject" && bulkNote.trim().length === 0}
        onOpenChange={(open) => !open && setBulkAction(null)}
        title={`Reject ${selectedPending.length} leave request(s)`}
        description="Provide a reason for rejecting these requests. Each request is decided independently; requests on a multi-level chain move to the next approver."
        placeholderApprove="Optional note"
        placeholderReject="e.g. Team crunch week — please re-plan"
        action="reject"
        confirmLabel="Reject all"
        loading={bulkAct.isPending}
        noteRequired
        onConfirm={(note) => {
          void bulkAct.mutateAsync({
            ids: selectedPending.map((r) => r.id),
            action: "reject",
            note,
          });
        }}
      />
    </div>
  );
}

/**
 * Team staffing context for one pending request (#110): loads the leave
 * preview for the requester's dates on demand and reports same-department
 * colleagues already on approved leave, so an approver sees coverage before
 * deciding. The query only runs once the approver expands the hint.
 */
function TeamAvailability({ request }: { request: LeaveRequestDTO }) {
  const [open, setOpen] = useState(false);
  const input = open && request.leaveTypeId
    ? {
        leaveTypeId: request.leaveTypeId,
        startDate: request.startDate,
        endDate: request.endDate,
        employeeId: request.employeeId,
        ...(request.halfDay ? { halfDay: true } : {}),
      }
    : null;
  const { data, isLoading, isError } = useLeavePreview(input, { enabled: open });

  return (
    <div className="mt-1">
      <Button
        variant="ghost"
        size="sm"
        className="h-7 px-2 text-xs text-muted-foreground"
        onClick={() => setOpen((v) => !v)}
        aria-expanded={open}
      >
        <Users className="mr-1 h-3.5 w-3.5" aria-hidden="true" />
        {open ? "Hide team availability" : "Check team availability"}
      </Button>
      {open && (
        isLoading ? (
          <p className="px-2 text-xs text-muted-foreground">Checking the team calendar…</p>
        ) : isError ? (
          <p className="px-2 text-xs text-muted-foreground">Team availability could not be checked.</p>
        ) : data ? (
          <p className="px-2 text-xs text-muted-foreground">
            {data.staffing.onLeaveCount === 0
              ? "No teammates are on leave on these dates."
              : `${data.staffing.onLeaveCount} teammate${data.staffing.onLeaveCount === 1 ? "" : "s"} already on leave on these dates${data.staffing.names.length > 0 ? `: ${data.staffing.names.join(", ")}` : ""}.`}
          </p>
        ) : null
      )}
    </div>
  );
}
