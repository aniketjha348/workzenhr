"use client";

// ESS Home manager-only widgets (#61): team attendance snapshot and approvals
// waiting on me. Both compose existing module queries (same cache keys as the
// Attendance board and Approvals inbox) — no second source of truth. Callers
// render these only for users holding the relevant permissions.

import { ArrowRight, CalendarDays, ClipboardList, Users } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { Badge } from "@/components/ui/badge";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { navigate } from "@/components/layout/router.client";
import { useTodaySummary } from "@/modules/attendance/services/att-queries";
import { useApprovalsInbox } from "@/modules/approvals/services/approval-queries";
import { useEssTeam } from "@/modules/employees/services/employee-ess-queries";
import { statusLabel, todayStr } from "@/shared/utils/format";

// ---------- MSS team pulse (#111) ----------

/**
 * Keka-parity manager pulse: direct reports with today's attendance, approved
 * leave covering today and pending leave counts, plus a jump to the Inbox.
 * Renders nothing for a user without direct reports (the endpoint is empty),
 * so it is safe to mount for every ESS user.
 */
export function TeamPulseSection({ enabled = true }: { enabled?: boolean }) {
  const teamQ = useEssTeam({ enabled });
  if (!enabled || teamQ.isLoading) {
    return null;
  }
  if (teamQ.isError) {
    return (
      <section aria-labelledby="ess-team-title" className="space-y-2">
        <h2 id="ess-team-title" className="text-sm font-semibold">Your team</h2>
        <Card className="p-0 shadow-xs">
          <CardContent className="p-4">
            <InlineErrorMessage
              message={teamQ.error instanceof Error ? teamQ.error.message : "Could not load your team pulse."}
              error={teamQ.error}
              onRetry={() => void teamQ.refetch()}
            />
          </CardContent>
        </Card>
      </section>
    );
  }
  const team = teamQ.data;
  const members = team?.members ?? [];
  if (!team || members.length === 0) {
    return null;
  }
  const onLeaveToday = members.filter((member) => member.onLeaveTypeName);
  return (
    <section aria-labelledby="ess-team-title" className="space-y-2">
      <h2 id="ess-team-title" className="text-sm font-semibold">Your team</h2>
      <Card className="shadow-xs">
        <CardHeader className="flex flex-row items-start justify-between space-y-0 pb-3">
          <div>
            <CardTitle as="h3" className="flex items-center gap-2 text-sm font-semibold">
              <Users className="h-4 w-4 text-muted-foreground" aria-hidden="true" /> Team pulse
              <Badge variant="secondary" className="tabular-nums">{team.members.length}</Badge>
            </CardTitle>
            <p className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-0.5 text-xs text-muted-foreground">
              <CalendarDays className="h-3 w-3" aria-hidden="true" />
              Today
              {team.attendanceVisible && (
                <>
                  <span aria-hidden="true">·</span>
                  <span>Present {team.present}</span>
                  <span aria-hidden="true">·</span>
                  <span>Absent {team.absent}</span>
                </>
              )}
              <span aria-hidden="true">·</span>
              <span>On leave {team.onLeave}</span>
              <span aria-hidden="true">·</span>
              <span>{team.pendingRequests} pending requests</span>
            </p>
          </div>
        </CardHeader>
        <CardContent className="space-y-3">
          {onLeaveToday.length > 0 && (
            <p className="rounded-md bg-muted/40 px-3 py-2 text-xs text-muted-foreground">
              <span className="font-medium text-foreground">On leave today:</span>{" "}
              {onLeaveToday.map((member) => `${member.name} (${member.onLeaveTypeName})`).join(", ")}
            </p>
          )}
          <ul className="divide-y rounded-lg border">
            {team.members.map((member) => (
              <li key={member.employeeId} className="flex flex-wrap items-center gap-2.5 px-3 py-2">
                <UserAvatar name={member.name} className="h-7 w-7" />
                <div className="min-w-0 flex-1">
                  <p className="truncate text-sm font-medium">{member.name}</p>
                  <p className="truncate text-xs text-muted-foreground">
                    {[member.designation, member.department].filter(Boolean).join(" · ")
                      || member.employeeCode || member.employmentStatus || "Team member"}
                  </p>
                </div>
                {member.onLeaveTypeName ? (
                  <Badge variant="secondary">{member.onLeaveTypeName}</Badge>
                ) : member.attendanceStatus ? (
                  <Badge variant="outline">{statusLabel(member.attendanceStatus)}</Badge>
                ) : null}
                {member.pendingLeaveCount > 0 && (
                  <Badge variant="outline" className="tabular-nums">
                    {member.pendingLeaveCount} pending
                  </Badge>
                )}
                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  aria-label={`Open ${member.name}`}
                  onClick={() => navigate(`/app/employees/${member.employeeId}`)}
                >
                  Open <ArrowRight className="ml-1 h-3.5 w-3.5" aria-hidden="true" />
                </Button>
              </li>
            ))}
          </ul>
          <Button
            type="button"
            variant="outline"
            size="sm"
            className="w-full"
            onClick={() => navigate("/app/inbox?tab=needs-action")}
          >
            Review approvals <ArrowRight className="ml-1.5 h-3.5 w-3.5" aria-hidden="true" />
          </Button>
        </CardContent>
      </Card>
    </section>
  );
}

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
          <dl className="grid grid-cols-2 gap-2 sm:grid-cols-4">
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
