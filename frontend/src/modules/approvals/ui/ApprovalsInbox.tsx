"use client";

// WorkZen HR - approval inbox list: requests waiting on the signed-in user.
// Leave and WFH requests can be decided right here (the owning route finalises
// and advances the chain); other modules deep-link to their own queue.
//
// Decision cockpit (#111):
// - every row shows its age with a green/amber/red TAT badge (SLA breach
//   actions belong to the backend workflow engine, issue #80);
// - multi-select is limited to one workflow level at a time and bulk
//   approve/reject accepts one shared note;
// - a rejection always needs a reason (enforced here and by the backend);
// - rows handed over by an out-of-office delegation say whose queue they are.
import { useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { ArrowRight, Clock, UserCheck, UserRound } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { navigate } from "@/components/layout/router.client";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Input } from "@/components/ui/input";
import { EmptyState } from "@/components/shared/EmptyState";
import { ReviewNoteDialog } from "@/components/shared/ReviewNoteDialog";
import { BulkActionBar, bulkOutcomeMessage, runBulk } from "@/components/shared/BulkActionBar";
import { attendanceKeys } from "@/modules/attendance/services/att-keys";
import { tatFor, tatTitle, type TatInfo } from "../services/approval-tat";
import type { InboxRow } from "../types";

const TAT_TONES: Record<TatInfo["state"], string> = {
  ON_TRACK: "border-success/30 bg-success-subtle text-success",
  DUE_SOON: "border-warning/40 bg-warning-subtle text-warning-foreground dark:text-warning",
  OVERDUE: "border-danger/30 bg-danger-subtle text-danger",
};

function TatBadge({ createdAt }: { createdAt: string }) {
  const info = tatFor(createdAt);
  if (!info) return null;
  return (
    <Badge variant="outline" className={TAT_TONES[info.state]} title={tatTitle(info)}>
      <Clock className="mr-1 h-3 w-3" aria-hidden="true" />
      {info.label}
    </Badge>
  );
}

export function InboxList({ rows }: { rows: InboxRow[] }) {
  const queryClient = useQueryClient();
  const [pending, setPending] = useState<{ row: InboxRow; action: "approve" | "reject" } | null>(null);
  const [deciding, setDeciding] = useState(false);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [bulkBusy, setBulkBusy] = useState<"approve" | "reject" | null>(null);
  const [bulkNote, setBulkNote] = useState("");

  if (!rows.length) {
    return <EmptyState title="No approvals waiting" description="Requests routed to you appear here." />;
  }

  // Leave and Work From Home rows can be decided inline; both endpoints accept
  // the same { action: "approve" | "reject", note? } body.
  const isDecidable = (row: InboxRow) =>
    row.entityType === "LEAVE_REQUEST" || row.entityType === "WFH_REQUEST";
  const decisionPath = (row: InboxRow) =>
    row.entityType === "WFH_REQUEST"
      ? `/api/v1/tenant/attendance/wfh/requests/${row.entityId}`
      : `/api/v1/tenant/leave/requests/${row.entityId}`;
  const decidableRows = rows.filter(isDecidable);
  const selectedRows = decidableRows.filter((row) => selected.has(row.id));
  // Bulk decisions are safe only within one workflow level: each level has its
  // own approver set and chain state, and the engine rejects out-of-order ones.
  const selectionLevel = selectedRows[0]?.level ?? null;
  const levelLocked = (row: InboxRow) =>
    selectionLevel !== null && row.level !== selectionLevel && !selected.has(row.id);
  const hasOtherLevels =
    selectionLevel !== null && decidableRows.some((row) => row.level !== selectionLevel);
  const toggleSelected = (id: string) =>
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  const invalidate = async (touched: InboxRow[]) => {
    await queryClient.invalidateQueries({ queryKey: ["approvals-inbox"] });
    if (touched.some((row) => row.entityType === "WFH_REQUEST")) {
      await queryClient.invalidateQueries({ queryKey: attendanceKeys.wfhRoot() });
    }
  };

  async function decide(note?: string) {
    if (!pending) return;
    const { row, action } = pending;
    setDeciding(true);
    try {
      const result = await api.patch<{ pendingApproval?: boolean }>(decisionPath(row), {
        action,
        ...(note ? { note } : {}),
      });
      toast.success(
        result?.pendingApproval
          ? "Approval recorded - moved to the next level."
          : action === "approve"
            ? "Approved."
            : "Rejected."
      );
      setPending(null);
      await invalidate([row]);
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Could not record the decision.");
    } finally {
      setDeciding(false);
    }
  }

  async function bulkDecide(action: "approve" | "reject") {
    const note = bulkNote.trim();
    if (action === "reject" && !note) {
      toast.error("Add a reason before rejecting.");
      return;
    }
    setBulkBusy(action);
    try {
      const outcome = await runBulk(
        selectedRows,
        (row) =>
          api.patch<{ pendingApproval?: boolean }>(decisionPath(row), {
            action,
            ...(note ? { note } : {}),
          }),
        (row) => row.title
      );
      const message = bulkOutcomeMessage(action === "approve" ? "approved" : "rejected", outcome);
      if (outcome.failed.length) toast.warning(message);
      else toast.success(message);
      setSelected(new Set());
      setBulkNote("");
      await invalidate(selectedRows);
    } finally {
      setBulkBusy(null);
    }
  }

  return (
    <div className="space-y-2">
      {rows.map((row) => (
        <div key={row.id} className="flex flex-wrap items-center justify-between gap-3 rounded-lg border bg-card p-3">
          <div className="flex min-w-0 items-start gap-3">
            {isDecidable(row) && (
              <Checkbox
                checked={selected.has(row.id)}
                disabled={levelLocked(row)}
                aria-label={`Select ${row.title}`}
                title={levelLocked(row) ? "Bulk actions are limited to one approval level at a time." : undefined}
                onCheckedChange={() => toggleSelected(row.id)}
                className="mt-0.5"
              />
            )}
            <UserRound className="mt-0.5 h-4 w-4 shrink-0 text-muted-foreground" aria-hidden="true" />
            <div className="min-w-0">
              <p className="truncate text-sm font-medium">{row.title}</p>
              <p className="truncate text-xs text-muted-foreground">{row.detail}</p>
              {row.delegatedFromEmail && (
                <p className="mt-1 flex items-center gap-1 text-2xs text-muted-foreground">
                  <UserCheck className="h-3 w-3" aria-hidden="true" />
                  Covering for {row.delegatedFromEmail}
                </p>
              )}
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <TatBadge createdAt={row.createdAt} />
            <Badge variant="outline">Level {row.level}</Badge>
            {isDecidable(row) ? (
              <>
                <Button size="sm" onClick={() => setPending({ row, action: "approve" })}>Approve</Button>
                <Button size="sm" variant="outline" onClick={() => setPending({ row, action: "reject" })}>Reject</Button>
              </>
            ) : (
              <Button
                size="sm"
                variant="outline"
                onClick={() => {
                  const target = row.link.startsWith("#") ? row.link.slice(1) : row.link;
                  if (target.startsWith("/") && !target.startsWith("//") && !target.startsWith("/\\")) {
                    navigate(target);
                  }
                }}
              >
                Review <ArrowRight className="ml-1 h-3.5 w-3.5" aria-hidden="true" />
              </Button>
            )}
          </div>
        </div>
      ))}

      {decidableRows.length > 0 && (
        <BulkActionBar
          count={selectedRows.length}
          onClear={() => {
            setSelected(new Set());
            setBulkNote("");
          }}
          label={selectionLevel === null ? "requests selected" : `requests selected · Level ${selectionLevel}`}
        >
          <Input
            value={bulkNote}
            onChange={(event) => setBulkNote(event.target.value)}
            placeholder="Shared note (required to reject)"
            aria-label="Shared note for bulk decision"
            className="h-8 w-52 bg-card text-xs"
          />
          <Button size="sm" disabled={bulkBusy !== null} onClick={() => void bulkDecide("approve")}>
            Approve selected
          </Button>
          <Button
            size="sm"
            variant="outline"
            disabled={bulkBusy !== null}
            onClick={() => void bulkDecide("reject")}
          >
            Reject selected
          </Button>
        </BulkActionBar>
      )}

      {hasOtherLevels && (
        <p className="text-xs text-muted-foreground" role="status">
          Bulk actions are limited to Level {selectionLevel} - clear the selection to switch levels.
        </p>
      )}

      <ReviewNoteDialog
        open={Boolean(pending)}
        onOpenChange={(open) => !open && setPending(null)}
        title={pending?.action === "approve" ? "Approve this request?" : "Reject this request?"}
        description={
          pending?.action === "approve"
            ? "If this is the final approval level, the request is finalised and balances are updated."
            : "The request is rejected, the reason is shown to the requester, and remaining levels are skipped."
        }
        action={pending?.action ?? "approve"}
        optionalSuffix={pending?.action === "approve" ? " (optional)" : ""}
        placeholderApprove="Optional note for the requester"
        placeholderReject="Why is this rejected? The requester will see this."
        confirmLabel={pending?.action === "approve" ? "Approve" : "Reject"}
        loading={deciding}
        noteRequired={pending?.action === "reject"}
        onConfirm={(note) => void decide(note)}
      />
    </div>
  );
}
