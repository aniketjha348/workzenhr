"use client";

// Recruitment — Analytics tab, split from RecruitmentPage.tsx.
import { Briefcase, CalendarClock, Timer, UserPlus, Users2 } from "lucide-react";
import { statusLabel } from "@/shared/utils/format";
import type { RecruitmentAnalytics } from "@/modules/recruitment/types";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { StatsCard } from "@/components/shared/StatsCard";
import { Card, CardContent } from "@/components/ui/card";
import { FunnelBars, HBarList } from "@/components/shared/ChartBars";
// ---------- Analytics ----------

export function AnalyticsTab({
  loading,
  error,
  data,
  onRetry,
}: {
  loading?: boolean;
  error?: string;
  data: RecruitmentAnalytics | null;
  onRetry?: () => void;
}) {
  if (error) return <InlineErrorMessage message={error} onRetry={onRetry} />;
  if (loading || !data) return <KpiSkeleton count={4} />;

  return (
    <div className="space-y-4">
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-6">
        <StatsCard title="Open jobs" value={data.openJobs} icon={<Briefcase className="h-5 w-5" />} variant="primary" />
        <StatsCard title="Active candidates" value={data.activeCandidates} icon={<Users2 className="h-5 w-5" />} variant="primary" />
        <StatsCard title="Interviews this week" value={data.interviewsThisWeek} icon={<CalendarClock className="h-5 w-5" />} variant="default" />
        <StatsCard title="Offers out" value={data.offersOutstanding} icon={<UserPlus className="h-5 w-5" />} variant="warning" />
        <StatsCard title="Hires this quarter" value={data.hiresThisQuarter} icon={<UserPlus className="h-5 w-5" />} variant="success" />
        <StatsCard title="Avg. time-to-hire" value={`${data.avgTimeToHireDays}d`} icon={<Timer className="h-5 w-5" />} variant="default" />
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        <Card className="p-0 shadow-xs">
          <CardContent className="p-5">
            <h3 className="text-sm font-medium">Hiring funnel</h3>
            <p className="mt-1 text-xs text-muted-foreground">Candidates per stage across all openings.</p>
            <div className="mt-4">
              {data.funnel.length === 0 ? (
                <p className="py-6 text-center text-sm text-muted-foreground">No candidates in the pipeline yet.</p>
              ) : (
                <>
                  <ul className="sr-only">
                    {data.funnel.map((d) => (
                      <li key={d.stage}>{`${statusLabel(d.stage)}: ${d.count}`}</li>
                    ))}
                  </ul>
                  <div aria-hidden="true">
                    <FunnelBars data={data.funnel} />
                  </div>
                </>
              )}
            </div>
          </CardContent>
        </Card>
        <Card className="p-0 shadow-xs">
          <CardContent className="p-5">
            <h3 className="text-sm font-medium">Open jobs by department</h3>
            <p className="mt-1 text-xs text-muted-foreground">Where the current openings sit.</p>
            <div className="mt-4">
              {data.byDepartment.length === 0 ? (
                <HBarList data={data.byDepartment} emptyLabel="No open openings right now." />
              ) : (
                <>
                  <ul className="sr-only">
                    {data.byDepartment.map((d) => (
                      <li key={d.name}>{`${d.name}: ${d.count}`}</li>
                    ))}
                  </ul>
                  <div aria-hidden="true">
                    <HBarList data={data.byDepartment} emptyLabel="No open openings right now." />
                  </div>
                </>
              )}
            </div>
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
