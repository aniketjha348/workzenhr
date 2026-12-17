"use client";

// Attendance — "Corrections" tab. Lists punch-correction requests: for
// reviewers (attendance:approve_corrections) pending cards carry a note
// input plus Approve / Reject; everyone sees their own requests' status.

import { useCallback, useState } from "react";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Check, Clock, X } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { ListResponse } from "@/shared/types/common.types";
import type { AttendanceCorrectionDTO } from "@/modules/attendance/types";
import { fmtDate, fmtTime, timeAgo } from "@/shared/utils/format";
import { EmptyState } from "@/components/shared/EmptyState";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { BulkActionBar, bulkOutcomeMessage, runBulk } from "@/components/shared/BulkActionBar";
import { Checkbox } from "@/components/ui/checkbox";
import { CorrectionDialog } from "./CorrectionDialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { cn } from "@/shared/utils/cn";

const STATUS_OPTIONS = [
  { value: "PENDING", label: "Pending" },
  { value: "APPROVED", label: "Approved" },
  { value: "REJECTED", label: "Rejected" },
];

export function CorrectionsTab() {
  const permissions = usePermissions();
  const canApprove = hasPerm(permissions, "attendance:approve_corrections");
  const qc = useQueryClient();

  const [status, setStatus] = useState("ALL");
  const [page, setPage] = useState(1);
  const [requestOpen, setRequestOpen] = useState(false);
  const [notes, setNotes] = useState<Record<string, string>>({});
  const [selected, setSelected] = useState<Set<string>>(new Set());

  const { data, error, isLoading, isError, refetch } = useQuery({
    queryKey: ["att", "corrections", status, page],
    queryFn: () => {
      const params = new URLSearchParams({ page: String(page), pageSize: "15" });
      if (status !== "ALL") params.set("status", status);
      return api.get<ListResponse<AttendanceCorrectionDTO>>(
        `/api/v1/tenant/attendance/corrections?${params.toString()}`
      );
    },
    placeholderData: keepPreviousData,
  });
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const review = useMutation({
    mutationFn: ({ id, action }: { id: string; action: "approve" | "reject" }) =>
      api.patch<AttendanceCorrectionDTO>(`/api/v1/tenant/attendance/corrections/${id}`, {
        action,
        note: notes[id]?.trim() || undefined,
      }),
    onSuccess: (data, vars) => {
      // An intermediate approval-chain decision leaves the request PENDING and
      // must not claim the attendance record was already corrected.
      if (data?.pendingApproval) {
        toast.success(
          data.nextLevel ? `Approval recorded — level ${data.nextLevel} is next.` : "Approval recorded — moved to the next level."
        );
      } else {
        toast.success(vars.action === "approve" ? "Correction approved — record updated." : "Correction rejected.");
      }
      setNotes((n) => {
        const next = { ...n };
        delete next[vars.id];
        return next;
      });
      qc.invalidateQueries({ queryKey: ["att"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const rows = data?.rows ?? [];
  const pending = rows.filter((c) => c.status === "PENDING");
  const reviewed = rows.filter((c) => c.status !== "PENDING");
  const selectedPending = pending.filter((c) => selected.has(c.id));
  const allPendingSelected = pending.length > 0 && selectedPending.length === pending.length;
  const toggleSelected = (id: string) =>
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });

  // Bulk decisions run per request (each has its own chain), then report
  // per-row outcomes - one failure never blocks the rest (#47).
  const bulkReview = useMutation({
    mutationFn: async (action: "approve" | "reject") => {
      const outcome = await runBulk(
        selectedPending,
        (c) =>
          api.patch<AttendanceCorrectionDTO>(`/api/v1/tenant/attendance/corrections/${c.id}`, {
            action,
            note: notes[c.id]?.trim() || undefined,
          }),
        (c) => c.employeeName
      );
      return { action, outcome };
    },
    onSuccess: ({ action, outcome }) => {
      const message = bulkOutcomeMessage(action === "approve" ? "approved" : "rejected", outcome);
      if (outcome.failed.length) toast.warning(message);
      else toast.success(message);
      setSelected(new Set());
      qc.invalidateQueries({ queryKey: ["att"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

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
        <Button onClick={() => setRequestOpen(true)}>Request correction</Button>
      </div>

      {canApprove && pending.length > 0 && (
        <div className="flex flex-wrap items-center gap-3">
          <label className="flex items-center gap-2 text-xs text-muted-foreground">
            <Checkbox
              checked={allPendingSelected}
              aria-label="Select all pending corrections on this page"
              onCheckedChange={() =>
                setSelected(
                  allPendingSelected ? new Set() : new Set(pending.map((c) => c.id))
                )
              }
            />
            Select all pending
          </label>
          {selectedPending.length > 0 && (
            <span className="text-xs tabular-nums text-muted-foreground">
              {selectedPending.length} selected
            </span>
          )}
        </div>
      )}

      {isLoading ? (
        <div className="space-y-3">
          {Array.from({ length: 3 }).map((_, i) => (
            <div key={i} className="h-28 animate-pulse rounded-lg border bg-muted/30" />
          ))}
        </div>
      ) : isError ? (
        <InlineErrorMessage message="Couldn't load correction requests." error={error} onRetry={handleRetry} />
      ) : rows.length === 0 ? (
        <EmptyState
          icon={Clock}
          title="No correction requests"
          description={status === "ALL" ? "Requests appear when an employee asks to fix a punch." : "No requests match this filter."}
        />
      ) : (
        <>
          <div className="space-y-3">
            {[...pending, ...reviewed].map((c) => (
              <div
                key={c.id}
                className={cn(
                  "rounded-lg border bg-card p-4 shadow-xs",
                  c.status === "PENDING" && "border-warning/30 dark:border-warning/30"
                )}
              >
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="flex items-center gap-3">
                    {c.status === "PENDING" && canApprove && (
                      <Checkbox
                        checked={selected.has(c.id)}
                        aria-label={`Select correction for ${c.employeeName}`}
                        onCheckedChange={() => toggleSelected(c.id)}
                      />
                    )}
                    <UserAvatar name={c.employeeName} />
                    <div>
                      <p className="text-sm font-medium">{c.employeeName}</p>
                      <p className="text-xs text-muted-foreground">
                        {fmtDate(c.date)} · requested{" "}
                        <span className="tabular-nums">
                          {fmtTime(c.requestedCheckIn)} – {fmtTime(c.requestedCheckOut)}
                        </span>
                      </p>
                    </div>
                  </div>
                  <div className="flex items-center gap-2">
                    <StatusBadge value={c.status} />
                    <span className="text-xs text-muted-foreground">{timeAgo(c.createdAt)}</span>
                  </div>
                </div>

                <p className="mt-2.5 text-sm text-muted-foreground">
                  <span className="font-medium text-foreground">Reason:</span> {c.reason}
                </p>

                {c.reviewNote && (
                  <p className="mt-1.5 text-xs text-muted-foreground">
                    <span className="font-medium">Review note:</span> {c.reviewNote}
                  </p>
                )}

                {c.status === "PENDING" && canApprove && (
                  <div className="mt-3 flex flex-wrap items-center gap-2">
                    <Input
                      value={notes[c.id] ?? ""}
                      onChange={(e) => setNotes((n) => ({ ...n, [c.id]: e.target.value }))}
                      placeholder="Optional review note"
                      aria-label="Review note"
                      className="h-8 w-full max-w-xs bg-card text-sm max-sm:min-h-11"
                    />
                    <MutButton
                      size="sm"
                      loading={review.isPending && review.variables?.id === c.id && review.variables?.action === "approve"}
                      onClick={() => review.mutate({ id: c.id, action: "approve" })}
                    >
                      <Check className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Approve
                    </MutButton>
                    <MutButton
                      size="sm"
                      variant="outline"
                      className="text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
                      loading={review.isPending && review.variables?.id === c.id && review.variables?.action === "reject"}
                      onClick={() => review.mutate({ id: c.id, action: "reject" })}
                    >
                      <X className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Reject
                    </MutButton>
                  </div>
                )}
              </div>
            ))}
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

      <BulkActionBar
        count={selectedPending.length}
        onClear={() => setSelected(new Set())}
        label="corrections selected"
      >
        <MutButton
          size="sm"
          loading={bulkReview.isPending && bulkReview.variables === "approve"}
          disabled={bulkReview.isPending}
          onClick={() => bulkReview.mutate("approve")}
        >
          <Check className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Approve selected
        </MutButton>
        <Button
          size="sm"
          variant="outline"
          disabled={bulkReview.isPending}
          onClick={() => bulkReview.mutate("reject")}
        >
          <X className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Reject selected
        </Button>
      </BulkActionBar>

      <CorrectionDialog open={requestOpen} onOpenChange={setRequestOpen} record={null} />
    </div>
  );
}
