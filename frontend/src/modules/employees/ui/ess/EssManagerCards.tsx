"use client";

// ESS Home manager-only widgets (#61): team attendance snapshot and approvals
// waiting on me. Both compose existing module queries (same cache keys as the
// Attendance board and Approvals inbox) — no second source of truth. Callers
// render these only for users holding the relevant permissions.

import { ArrowRight, ClipboardList, Users } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { Badge } from "@/components/ui/badge";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { navigate } from "@/components/layout/router.client";
import { useTodaySummary } from "@/modules/attendance/services/att-queries";
import { useApprovalsInbox } from "@/modules/approvals/services/approval-queries";
import { todayStr } from "@/shared/utils/format";

/** Live today snapshot of the whole team (requires attendance:read_all). */
export function TeamAttendanceCard() {
  const today = todayStr();
  const summary = useTodaySummary(today);
  const totals = summary.data?.totals;
  const stats = totals
    ? [
        { label: "Present", value: totals.present },
        { label: "Late", value: totals.late },
        { label: "Absent", value: totals.absent },
        { label: "On leave", value: totals.onLeave },
      ]
    : [];

  return (
    <Card className="shadow-xs">
      <CardHeader className="pb-3">
        <CardTitle as="h2" className="flex items-center gap-2 text-sm font-semibold">
          <Users className="h-4 w-4 text-muted-foreground" aria-hidden="true" /> Team attendance today
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-3">
        {summary.isLoading ? (
          <Skeleton className="h-14 w-full" />
        ) : summary.isError ? (
          <InlineErrorMessage
            message={summary.error instanceof Error ? summary.error.message : "Could not load today's attendance."}
            error={summary.error}
            onRetry={() => void summary.refetch()}
          />
        ) : (
          <dl className="grid grid-cols-4 gap-2">
            {stats.map((stat) => (
              <div key={stat.label} className="rounded-lg border bg-muted/30 px-2 py-2 text-center">
                <dt className="text-2xs text-muted-foreground">{stat.label}</dt>
                <dd className="text-lg font-semibold tabular-nums">{stat.value}</dd>
              </div>
            ))}
          </dl>
        )}
        <Button
          type="button"
          variant="outline"
          size="sm"
          className="w-full"
          onClick={() => navigate("/app/attendance?tab=today")}
        >
          Open today&apos;s board <ArrowRight className="ml-1.5 h-3.5 w-3.5" aria-hidden="true" />
        </Button>
      </CardContent>
    </Card>
  );
}

/** Approvals waiting on the signed-in manager (same query as the inbox). */
export function ApprovalsSnapshotCard() {
  const inboxQ = useApprovalsInbox();
  const rows = inboxQ.data?.rows ?? [];

  return (
    <Card className="shadow-xs">
      <CardHeader className="pb-3">
        <CardTitle as="h2" className="flex items-center gap-2 text-sm font-semibold">
          <ClipboardList className="h-4 w-4 text-muted-foreground" aria-hidden="true" /> Approvals waiting on you
          {rows.length > 0 && <Badge variant="secondary" className="tabular-nums">{rows.length}</Badge>}
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-3">
        {inboxQ.isLoading ? (
          <Skeleton className="h-14 w-full" />
        ) : inboxQ.isError ? (
          <InlineErrorMessage
            message={inboxQ.error instanceof Error ? inboxQ.error.message : "Could not load approvals."}
            error={inboxQ.error}
            onRetry={() => void inboxQ.refetch()}
          />
        ) : rows.length === 0 ? (
          <p className="text-sm text-muted-foreground">Nothing is waiting on you right now.</p>
        ) : (
          <ul className="divide-y rounded-lg border">
            {rows.slice(0, 3).map((row) => (
              <li key={row.id} className="px-3 py-2">
                <p className="truncate text-sm font-medium">{row.title}</p>
                <p className="truncate text-xs text-muted-foreground">{row.detail}</p>
              </li>
            ))}
          </ul>
        )}
        <Button
          type="button"
          variant="outline"
          size="sm"
          className="w-full"
          onClick={() => navigate("/app/inbox?tab=needs-action")}
        >
          Review in Inbox <ArrowRight className="ml-1.5 h-3.5 w-3.5" aria-hidden="true" />
        </Button>
      </CardContent>
    </Card>
  );
}
