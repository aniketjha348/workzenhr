"use client";

// Dashboard — recent activity + recruitment snapshot, split from DashboardPage.tsx.
import { Activity, Briefcase, Users, Video, type LucideIcon } from "lucide-react";
import { FadeIn } from "@/components/shared/Motion";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { navigate } from "@/components/layout/router.client";
import { timeAgo } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";
import type { OverviewDTO } from "./DashboardShared";

function SnapshotStat({
  icon: Icon,
  label,
  value,
  tint,
}: {
  icon: LucideIcon;
  label: string;
  value: number;
  tint: string;
}) {
  return (
    <div className="flex items-center justify-between gap-3 rounded-lg bg-muted p-3">
      <span className="flex items-center gap-2 text-sm text-foreground">
        <Icon className={cn("h-4 w-4 shrink-0", tint)} aria-hidden="true" />
        {label}
      </span>
      <span className="text-sm font-semibold tabular-nums text-foreground">{value}</span>
    </div>
  );
}

export function DashboardActivity({ data, canViewRecruitment }: { data: OverviewDTO; canViewRecruitment: boolean }) {
  const items = data.recentActivities.slice(0, 8);
  return (
    <div className="grid h-full gap-6 md:grid-cols-2">
      <FadeIn className="h-full">
        <Card className="h-full gap-0 rounded-lg p-6 shadow-xs">
          <CardHeader className="flex flex-row items-center justify-between space-y-0 px-0 pb-4">
            <CardTitle as="h3" className="flex items-center gap-2 text-lg font-semibold">
              <Activity className="h-5 w-5 shrink-0 text-primary" aria-hidden="true" />
              Recent activity
            </CardTitle>
            {items.length > 0 && (
              <span className="rounded-full bg-muted px-2 py-0.5 text-2xs font-medium tabular-nums text-muted-foreground">
                latest {items.length}
              </span>
            )}
          </CardHeader>
          <CardContent className="px-0">
            {items.length === 0 ? (
              <p className="rounded-lg bg-muted p-4 text-center text-sm text-muted-foreground">
                No activity recorded yet.
              </p>
            ) : (
              <ol className="space-y-2">
                {items.map((a) => (
                  <li key={a.id} className="rounded-lg bg-muted p-3">
                    <div className="flex items-start justify-between gap-3">
                      <p className="line-clamp-2 text-sm leading-snug" title={a.summary}>{a.summary}</p>
                      <span className="shrink-0 text-xs tabular-nums text-muted-foreground">{timeAgo(a.createdAt)}</span>
                    </div>
                    <p className="mt-0.5 truncate text-xs text-muted-foreground">{a.actorEmail}</p>
                  </li>
                ))}
              </ol>
            )}
          </CardContent>
        </Card>
      </FadeIn>

      <FadeIn className="h-full">
        <Card className="h-full gap-0 rounded-lg p-6 shadow-xs">
          <CardHeader className="flex flex-row items-center justify-between space-y-0 px-0 pb-4">
            <CardTitle as="h3" className="flex items-center gap-2 text-lg font-semibold">
              <Briefcase className="h-5 w-5 shrink-0 text-info" aria-hidden="true" />
              Recruitment snapshot
            </CardTitle>
            {canViewRecruitment && (
              <Button type="button" variant="link" size="sm" data-compact="" className="h-auto p-0 text-xs" onClick={() => navigate("/app/recruitment")}>
                Open recruitment
              </Button>
            )}
          </CardHeader>
          <CardContent className="px-0">
            {canViewRecruitment ? (
              <div className="space-y-3">
                <SnapshotStat icon={Briefcase} tint="text-primary" label="Open jobs" value={data.recruitmentSnapshot.openJobs} />
                <SnapshotStat icon={Users} tint="text-info" label="Active candidates" value={data.recruitmentSnapshot.activeCandidates} />
                <SnapshotStat icon={Video} tint="text-success" label="Interviews this week" value={data.recruitmentSnapshot.interviewsThisWeek} />
              </div>
            ) : (
              <p className="rounded-lg bg-muted p-3 text-sm text-muted-foreground">
                Available to roles with hiring access (<code className="text-xs">recruitment:read</code>).
              </p>
            )}
          </CardContent>
        </Card>
      </FadeIn>
    </div>
  );
}
