"use client";

// Recruitment — Analytics tab, split from RecruitmentPage.tsx.
import { Briefcase, CalendarClock, Timer, UserPlus, Users2 } from "lucide-react";
import type { RecruitmentAnalytics } from "@/modules/recruitment/types";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { StatCard } from "@/components/shared/StatCard";
import { Card, CardContent } from "@/components/ui/card";
import { FunnelBars, HBarList } from "@/components/shared/ChartBars";
// ---------- Analytics ----------

export function AnalyticsTab({ loading, error, data }: { loading?: boolean; error?: string; data: RecruitmentAnalytics | null }) {
  if (error) return <InlineErrorMessage message={error} />;
  if (loading || !data) return <KpiSkeleton count={4} />;

  return (
    <div className="space-y-6">
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-6">
        <StatCard label="Open jobs" value={data.openJobs} icon={Briefcase} iconClassName="text-primary" />
        <StatCard label="Active candidates" value={data.activeCandidates} icon={Users2} iconClassName="text-primary" />
        <StatCard label="Interviews this week" value={data.interviewsThisWeek} icon={CalendarClock} iconClassName="text-primary" />
        <StatCard label="Offers out" value={data.offersOutstanding} icon={UserPlus} iconClassName="text-warning" />
        <StatCard label="Hires this quarter" value={data.hiresThisQuarter} icon={UserPlus} iconClassName="text-primary" />
        <StatCard label="Avg. time-to-hire" value={`${data.avgTimeToHireDays}d`} icon={Timer} iconClassName="text-info" />
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        <Card className="shadow-xs">
          <CardContent className="p-5">
            <p className="text-sm font-medium">Hiring funnel</p>
            <p className="mt-1 text-xs text-muted-foreground">Candidates per stage across all openings.</p>
            <div className="mt-4">
              <FunnelBars data={data.funnel} />
            </div>
          </CardContent>
        </Card>
        <Card className="shadow-xs">
          <CardContent className="p-5">
            <p className="text-sm font-medium">Open jobs by department</p>
            <p className="mt-1 text-xs text-muted-foreground">Where the current openings sit.</p>
            <div className="mt-4">
              <HBarList data={data.byDepartment} emptyLabel="No open openings right now." />
            </div>
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
