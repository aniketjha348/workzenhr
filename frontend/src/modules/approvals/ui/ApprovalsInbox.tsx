"use client";

// WorkZen HR — approval inbox list: requests waiting on the signed-in user.
// Leave requests can be decided right here (the leave route owns finalisation
// and chain advancement); other modules deep-link to their own queue.
import { useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { ArrowRight, UserRound } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { navigate } from "@/components/layout/router.client";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { EmptyState } from "@/components/shared/EmptyState";
import type { InboxRow } from "../types";

export function InboxList({ rows }: { rows: InboxRow[] }) {
  const queryClient = useQueryClient();
  const [pending, setPending] = useState<{ row: InboxRow; action: "approve" | "reject" } | null>(null);

  if (!rows.length) {
    return <EmptyState title="No approvals waiting" description="Requests routed to you appear here." />;
  }

  async function decide() {
    if (!pending) return;
    const { row, action } = pending;
    try {
      const result = await api.patch<{ pendingApproval?: boolean }>(`/api/v1/tenant/leave/requests/${row.entityId}`, { action });
      toast.success(
        result?.pendingApproval
          ? "Approval recorded — moved to the next level."
          : action === "approve"
            ? "Approved."
            : "Rejected."
      );
      await queryClient.invalidateQueries({ queryKey: ["approvals-inbox"] });
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Could not record the decision.");
    }
  }

  return (
    <div className="space-y-2">
      {rows.map((row) => (
        <div key={row.id} className="flex flex-wrap items-center justify-between gap-3 rounded-lg border bg-card p-3">
          <div className="flex min-w-0 items-start gap-3">
            <UserRound className="mt-0.5 h-4 w-4 shrink-0 text-muted-foreground" aria-hidden="true" />
            <div className="min-w-0">
              <p className="truncate text-sm font-medium">{row.title}</p>
              <p className="truncate text-xs text-muted-foreground">{row.detail}</p>
            </div>
          </div>
          <div className="flex items-center gap-2">
            <Badge variant="outline">Level {row.level}</Badge>
            {row.entityType === "LEAVE_REQUEST" ? (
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
