"use client";

// Dashboard — pending leave requests card, split from DashboardPage.tsx.
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Check, X } from "lucide-react";
import { toast } from "sonner";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { LeaveTypePill } from "@/modules/leave/ui/LeaveTypePill";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate } from "@/shared/utils/format";
import { navigate } from "@/components/layout/router.client";
import type { LeaveRequestDTO } from "@/modules/leave/types";

export function PendingLeavesCard({ requests, canApprove, canViewLeave }: { requests: LeaveRequestDTO[]; canApprove: boolean; canViewLeave: boolean }) {
  const qc = useQueryClient();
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

  return (
    <Card className="shadow-xs">
      <CardHeader className="flex flex-row items-start justify-between space-y-0 pb-3">
        <div>
          <CardTitle className="text-sm font-semibold">Pending leave requests</CardTitle>
          <p className="mt-1 text-xs text-muted-foreground">Awaiting a decision</p>
        </div>
        {canViewLeave && (
          <button onClick={() => navigate("/app/leave")} className="text-xs font-medium text-primary hover:underline">
            View all
          </button>
        )}
      </CardHeader>
      <CardContent>
        {requests.length === 0 ? (
          <p className="py-8 text-center text-sm text-muted-foreground">No pending leave requests.</p>
        ) : (
          <ul className="space-y-3">
            {requests.map((r) => {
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
                    <div className="flex shrink-0 items-center gap-1">
                      <button
                        onClick={() => mutation.mutate({ id: r.id, action: "approve" })}
                        disabled={busy}
                        title="Approve"
                        aria-label={`Approve leave for ${r.employeeName}`}
                        className="rounded-md border bg-card p-1.5 text-success hover:bg-success-subtle disabled:opacity-50 dark:hover:bg-success-subtle"
                      >
                        <Check className="h-3.5 w-3.5" />
                      </button>
                      <button
                        onClick={() => mutation.mutate({ id: r.id, action: "reject" })}
                        disabled={busy}
                        title="Reject"
                        aria-label={`Reject leave for ${r.employeeName}`}
                        className="rounded-md border bg-card p-1.5 text-danger hover:bg-danger-subtle disabled:opacity-50 dark:hover:bg-danger-subtle"
                      >
                        <X className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  )}
                </li>
              );
            })}
          </ul>
        )}
      </CardContent>
    </Card>
  );
}
