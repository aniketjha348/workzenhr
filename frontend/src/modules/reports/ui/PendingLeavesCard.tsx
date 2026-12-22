"use client";

// Dashboard — pending leave requests card, split from DashboardPage.tsx.
//
// Canonical-queue rule (#111): the dashboard never renders its own decision
// list. It shows what is waiting and navigates to the unified Inbox filtered
// to leave, so there is exactly one place where a decision is recorded.
import { ArrowRight, CalendarDays } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { FadeIn } from "@/components/shared/Motion";
import { LeaveTypePill } from "@/modules/leave/ui/LeaveTypePill";
import { fmtDate } from "@/shared/utils/format";
import { navigate } from "@/components/layout/router.client";
import type { LeaveRequestDTO } from "@/modules/leave/types";

const MAX_VISIBLE = 6;
const LEAVE_INBOX = "/app/inbox?tab=needs-action&module=LEAVE";

export function PendingLeavesCard({
  requests,
  canApprove,
  canViewLeave,
}: {
  requests: LeaveRequestDTO[];
  canApprove: boolean;
  canViewLeave?: boolean;
}) {
  const range = (r: LeaveRequestDTO) =>
    r.startDate === r.endDate ? fmtDate(r.startDate) : `${fmtDate(r.startDate)} – ${fmtDate(r.endDate)}`;
  const visible = requests.slice(0, MAX_VISIBLE);
  const hiddenCount = Math.max(0, requests.length - visible.length);

  return (
    <FadeIn className="h-full">
      <Card className="h-full gap-0 rounded-lg p-5 shadow-xs">
        <CardHeader className="flex flex-row items-start justify-between space-y-0 px-0 pb-4">
          <div>
            <CardTitle as="h3" className="flex items-center gap-2 text-base font-semibold">
              <CalendarDays className="h-5 w-5 shrink-0 text-warning" aria-hidden="true" />
              Pending leave requests
            </CardTitle>
            <p className="mt-1 text-sm text-muted-foreground">Awaiting a decision in your Inbox</p>
          </div>
          {canApprove && (
            <Button
              type="button"
              variant="link"
              size="sm"
              data-compact=""
              className="h-auto p-0 text-xs"
              onClick={() => navigate(LEAVE_INBOX)}
            >
              Review in Inbox
            </Button>
          )}
          {canViewLeave && !canApprove && (
            <Button
              type="button"
              variant="link"
              size="sm"
              data-compact=""
              className="h-auto p-0 text-xs"
              onClick={() => navigate("/app/leave")}
            >
              View all
            </Button>
          )}
        </CardHeader>
        <CardContent className="px-0">
          {visible.length === 0 ? (
            <p className="rounded-lg bg-muted p-4 text-center text-sm text-muted-foreground">
              No pending leave requests.
            </p>
          ) : (
            <ul className="space-y-3">
              {visible.map((r) => (
                <li key={r.id} className="flex items-center justify-between gap-3 rounded-lg bg-muted p-3">
                  <div className="min-w-0 flex-1">
                    <div className="flex flex-wrap items-center gap-1.5">
                      <p className="truncate text-sm font-medium">{r.employeeName}</p>
                      <LeaveTypePill name={r.leaveTypeName} colorKey={r.colorKey} />
                    </div>
                    <p className="mt-0.5 text-xs text-muted-foreground">
                      {range(r)} · {r.days} {r.days === 1 ? "day" : "days"}
                    </p>
                  </div>
                </li>
              ))}
            </ul>
          )}
          {canApprove && (requests.length > 0 || hiddenCount > 0) && (
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="mt-4 w-full"
              onClick={() => navigate(LEAVE_INBOX)}
            >
              {hiddenCount > 0 ? `Review all ${requests.length} requests` : "Review in Inbox"}
              <ArrowRight className="ml-1.5 h-3.5 w-3.5" aria-hidden="true" />
            </Button>
          )}
        </CardContent>
      </Card>
    </FadeIn>
  );
}
