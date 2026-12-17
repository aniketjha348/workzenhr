"use client";

// WorkZen HR - approval inbox list: requests waiting on the signed-in user.
// Leave requests can be decided right here (the leave route owns finalisation
// and chain advancement); other modules deep-link to their own queue.
// Bulk decisions (#47) run per row and report partial failures.
import { useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { ArrowRight, UserRound } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { navigate } from "@/components/layout/router.client";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { EmptyState } from "@/components/shared/EmptyState";
import { BulkActionBar, bulkOutcomeMessage, runBulk } from "@/components/shared/BulkActionBar";
import type { InboxRow } from "../types";
import { attendanceKeys } from "@/modules/attendance/services/att-keys";

export function InboxList({ rows }: { rows: InboxRow[] }) {
  const queryClient = useQueryClient();
  const [pending, setPending] = useState<{ row: InboxRow; action: "approve" | "reject" } | null>(null);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [bulkBusy, setBulkBusy] = useState<"approve" | "reject" | null>(null);

  if (!rows.length) {
    return <EmptyState title="No approvals waiting" description="Requests routed to you appear here." />;
  }

  // Leave and Work From Home rows can be decided inline; both endpoints accept
  // the same { action: "approve" | "reject" } body.
  const isDecidable = (row: InboxRow) =>
    row.entityType === "LEAVE_REQUEST" || row.entityType === "WFH_REQUEST";
  const decisionPath = (row: InboxRow) =>
    row.entityType === "WFH_REQUEST"
      ? `/api/v1/tenant/attendance/wfh/requests/${row.entityId}`
      : `/api/v1/tenant/leave/requests/${row.entityId}`;
  const decidableRows = rows.filter(isDecidable);
  const selectedLeave = decidableRows.filter((row) => selected.has(row.id));
  const toggleSelected = (id: string) =>
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });

  async function decide() {
    if (!pending) return;
    const { row, action } = pending;
    try {
      const result = await api.patch<{ pendingApproval?: boolean }>(decisionPath(row), { action });
      toast.success(
        result?.pendingApproval
          ? "Approval recorded - moved to the next level."
          : action === "approve"
            ? "Approved."
            : "Rejected."
      );
      await queryClient.invalidateQueries({ queryKey: ["approvals-inbox"] });
      if (row.entityType === "WFH_REQUEST") {
        await queryClient.invalidateQueries({ queryKey: attendanceKeys.wfhRoot() });
      }
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Could not record the decision.");
    }
  }

  async function bulkDecide(action: "approve" | "reject") {
    setBulkBusy(action);
    try {
      const outcome = await runBulk(
        selectedLeave,
        (row) =>
          api.patch<{ pendingApproval?: boolean }>(decisionPath(row), { action }),
        (row) => row.title
      );
      const message = bulkOutcomeMessage(action === "approve" ? "approved" : "rejected", outcome);
      if (outcome.failed.length) toast.warning(message);
      else toast.success(message);
      setSelected(new Set());
      await queryClient.invalidateQueries({ queryKey: ["approvals-inbox"] });
      if (selectedLeave.some((row) => row.entityType === "WFH_REQUEST")) {
        await queryClient.invalidateQueries({ queryKey: attendanceKeys.wfhRoot() });
      }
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
                aria-label={`Select ${row.title}`}
                onCheckedChange={() => toggleSelected(row.id)}
                className="mt-0.5"
              />
            )}
            <UserRound className="mt-0.5 h-4 w-4 shrink-0 text-muted-foreground" aria-hidden="true" />
            <div className="min-w-0">
              <p className="truncate text-sm font-medium">{row.title}</p>
              <p className="truncate text-xs text-muted-foreground">{row.detail}</p>
            </div>
          </div>
          <div className="flex items-center gap-2">
            <Badge variant="outline">Level {row.level}</Badge>
            {isDecidable(row) ? (
              <>
                <Button size="sm" onClick={() => setPending({ row, action: "approve" })}>Approve</Button>
                <Button size="sm" variant="outline" onClick={() => setPending({ row, action: "reject" })}>Reject</Button>
              </>
            ) : (
              <Button size="sm" variant="outline" onClick={() => navigate(row.link)}>
                Review <ArrowRight className="ml-1 h-3.5 w-3.5" aria-hidden="true" />
              </Button>
            )}
          </div>
        </div>
      ))}

      {decidableRows.length > 0 && (
        <BulkActionBar
          count={selectedLeave.length}
          onClear={() => setSelected(new Set())}
          label="requests selected"
        >
          <Button size="sm" disabled={bulkBusy !== null} onClick={() => void bulkDecide("approve")}>
            Approve selected
          </Button>
          <Button size="sm" variant="outline" disabled={bulkBusy !== null} onClick={() => void bulkDecide("reject")}>
            Reject selected
          </Button>
        </BulkActionBar>
      )}

      <ConfirmDialog
        open={Boolean(pending)}
        onOpenChange={(open) => !open && setPending(null)}
        title={pending?.action === "approve" ? "Approve this request?" : "Reject this request?"}
        description={
          pending?.action === "approve"
            ? "If this is the final approval level, the leave is finalised and balances are updated."
            : "The request is rejected and any remaining approval levels are skipped."
        }
        confirmLabel={pending?.action === "approve" ? "Approve" : "Reject"}
        destructive={pending?.action === "reject"}
        onConfirm={decide}
      />
    </div>
  );
}
