"use client";

// Dashboard — pending leave requests card, split from DashboardPage.tsx.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Check, X } from "lucide-react";
import { toast } from "sonner";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { LeaveTypePill } from "@/modules/leave/ui/LeaveTypePill";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate } from "@/shared/utils/format";
import { navigate } from "@/components/layout/router.client";
import type { LeaveRequestDTO } from "@/modules/leave/types";

const MAX_VISIBLE = 6;

export function PendingLeavesCard({ requests, canApprove, canViewLeave }: { requests: LeaveRequestDTO[]; canApprove: boolean; canViewLeave: boolean }) {
  const qc = useQueryClient();
  const [rejectTarget, setRejectTarget] = useState<LeaveRequestDTO | null>(null);
  const mutation = useMutation({
    mutationFn: (vars: { id: string; action: "approve" | "reject" }) =>
      api.patch(`/api/v1/tenant/leave/requests/${vars.id}`, { action: vars.action }),
    onSuccess: (_res, vars) => {
      toast.success(vars.action === "approve" ? "Leave request approved" : "Leave request rejected");
      void qc.invalidateQueries({ queryKey: ["tenant", "overview"] });
      void qc.invalidateQueries({ queryKey: ["tenant", "leave"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const range = (r: LeaveRequestDTO) =>
    r.startDate === r.endDate ? fmtDate(r.startDate) : `${fmtDate(r.startDate)} – ${fmtDate(r.endDate)}`;
  const visible = requests.slice(0, MAX_VISIBLE);
  const hiddenCount = Math.max(0, requests.length - visible.length);

  return (
    <Card>
      <CardHeader className="flex flex-row items-start justify-between space-y-0 pb-3">
        <div>
          <CardTitle className="text-sm font-semibold">Pending leave requests</CardTitle>
          <p className="mt-1 text-xs text-muted-foreground">Awaiting a decision</p>
        </div>
        {canViewLeave && (
          <Button type="button" variant="link" size="sm" data-compact="" className="h-auto p-0 text-xs" onClick={() => navigate("/app/leave")}>
            View all
          </Button>
        )}
      </CardHeader>
      <CardContent>
        {visible.length === 0 ? (
          <p className="py-8 text-center text-sm text-muted-foreground">No pending leave requests.</p>
        ) : (
          <ul className="space-y-3">
            {visible.map((r) => {
              const busy = mutation.isPending && mutation.variables?.id === r.id;
              return (
                <li key={r.id} className="flex items-center gap-3">
                  <UserAvatar name={r.employeeName} />
                  <div className="min-w-0 flex-1">
                    <div className="flex flex-wrap items-center gap-1.5">
                      <p className="truncate text-sm font-medium">{r.employeeName}</p>
                      <LeaveTypePill name={r.leaveTypeName} colorKey={r.colorKey} />
                    </div>
                    <p className="mt-0.5 text-xs text-muted-foreground">
                      {range(r)} · {r.days} {r.days === 1 ? "day" : "days"}
                    </p>
                  </div>
                  {canApprove && (
                    <div className="flex shrink-0 items-center gap-2">
                      <Button
                        type="button"
                        variant="outline"
                        size="icon"
                        onClick={() => mutation.mutate({ id: r.id, action: "approve" })}
                        disabled={busy}
                        title="Approve"
                        aria-label={`Approve leave for ${r.employeeName}`}
                        className="h-8 w-8 text-success hover:bg-success-subtle hover:text-success dark:hover:bg-success-subtle"
                      >
                        <Check className="h-3.5 w-3.5" aria-hidden="true" />
                      </Button>
                      <Button
                        type="button"
                        variant="outline"
                        size="icon"
                        onClick={() => setRejectTarget(r)}
                        disabled={busy}
                        title="Reject"
                        aria-label={`Reject leave for ${r.employeeName}`}
                        className="h-8 w-8 text-danger hover:bg-danger-subtle hover:text-danger dark:hover:bg-danger-subtle"
                      >
                        <X className="h-3.5 w-3.5" aria-hidden="true" />
                      </Button>
                    </div>
                  )}
                </li>
              );
            })}
          </ul>
        )}
        {hiddenCount > 0 && canViewLeave && (
          <p className="mt-3 text-xs text-muted-foreground">
            +{hiddenCount} more awaiting review in Leave
          </p>
        )}
      </CardContent>
      <ConfirmDialog
        open={Boolean(rejectTarget)}
        onOpenChange={(open) => {
          if (!open) setRejectTarget(null);
        }}
        title="Reject leave request"
        description={
          rejectTarget
            ? `Reject ${rejectTarget.employeeName}'s ${rejectTarget.leaveTypeName} request (${range(rejectTarget)}, ${rejectTarget.days} ${rejectTarget.days === 1 ? "day" : "days"})?`
            : undefined
        }
        confirmLabel="Reject request"
        destructive
        onConfirm={async () => {
          if (!rejectTarget) return;
          await mutation.mutateAsync({ id: rejectTarget.id, action: "reject" });
        }}
      />
    </Card>
  );
}
