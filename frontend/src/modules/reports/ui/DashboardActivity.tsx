"use client";

// Dashboard — recent activity + recruitment snapshot, split from DashboardPage.tsx.
import { Activity, Briefcase, Users, Video } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { navigate } from "@/components/layout/router.client";
import { timeAgo } from "@/shared/utils/format";
import type { OverviewDTO } from "./DashboardShared";

function SnapshotStat({ icon: Icon, label, value }: { icon: typeof Briefcase; label: string; value: number }) {
  return (
    <div className="rounded-lg border bg-muted/30 p-3 text-center">
      <Icon className="mx-auto h-4 w-4 text-primary-strong" aria-hidden="true" />
      <p className="mt-1.5 text-xl font-semibold tabular-nums">{value}</p>
      <p className="text-xs leading-tight text-muted-foreground">{label}</p>
    </div>
  );
}

export function DashboardActivity({ data, canViewRecruitment }: { data: OverviewDTO; canViewRecruitment: boolean }) {
  const items = data.recentActivities.slice(0, 8);
  return (
    <div className="grid gap-4 md:grid-cols-2">
      <Card>
        <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-3">
          <CardTitle as="h3" className="flex items-center gap-2 text-sm font-semibold">
            <span className="flex h-6 w-6 shrink-0 items-center justify-center rounded-md bg-primary/10 text-primary-strong" aria-hidden="true">
              <Activity className="h-3.5 w-3.5" />
            </span>
            Recent activity
          </CardTitle>
          {items.length > 0 && (
            <span className="rounded-full bg-muted px-2 py-0.5 text-2xs font-medium tabular-nums text-muted-foreground">
              latest {items.length}
            </span>
          )}
        </CardHeader>
        <CardContent>
          {items.length === 0 ? (
            <p className="py-8 text-center text-sm text-muted-foreground">No activity recorded yet.</p>
          ) : (
            <ol className="relative space-y-0">
              {items.map((a, i) => (
                <li key={a.id} className="group relative flex gap-3 pb-3.5 last:pb-0">
                  {/* timeline rail: a vertical line joining each dot, stopping at the last item */}
                  <div className="flex flex-col items-center pt-1.5">
                    <span className="h-2 w-2 shrink-0 rounded-full bg-primary/70 ring-4 ring-primary/10" />
                    {i < items.length - 1 && <span className="mt-1 w-px flex-1 bg-border" aria-hidden />}
                  </div>
                  <div className="min-w-0 flex-1">
                    <p className="line-clamp-2 text-sm leading-snug" title={a.summary}>{a.summary}</p>
                    <p className="mt-0.5 truncate text-xs text-muted-foreground">{a.actorEmail}</p>
                  </div>
                  <span className="shrink-0 pt-0.5 text-xs tabular-nums text-muted-foreground">{timeAgo(a.createdAt)}</span>
                </li>
              ))}
            </ol>
          )}
        </CardContent>
      </Card>

      <Card>
        <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-3">
          <CardTitle as="h3" className="flex items-center gap-2 text-sm font-semibold">
            <span className="flex h-6 w-6 shrink-0 items-center justify-center rounded-md bg-info/10 text-info" aria-hidden="true">
              <Briefcase className="h-3.5 w-3.5" />
            </span>
            Recruitment snapshot
          </CardTitle>
          {canViewRecruitment && (
            <Button type="button" variant="link" size="sm" data-compact="" className="h-auto p-0 text-xs" onClick={() => navigate("/app/recruitment")}>
              Open recruitment
            </Button>
          )}
        </CardHeader>
        <CardContent>
          {canViewRecruitment ? (
            <div className="grid grid-cols-1 min-[420px]:grid-cols-3 gap-3">
              <SnapshotStat icon={Briefcase} label="Open jobs" value={data.recruitmentSnapshot.openJobs} />
              <SnapshotStat icon={Users} label="Active candidates" value={data.recruitmentSnapshot.activeCandidates} />
              <SnapshotStat icon={Video} label="Interviews this week" value={data.recruitmentSnapshot.interviewsThisWeek} />
            </div>
          ) : (
            <p className="text-sm text-muted-foreground">Available to roles with hiring access (<code className="text-xs">recruitment:read</code>).</p>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
