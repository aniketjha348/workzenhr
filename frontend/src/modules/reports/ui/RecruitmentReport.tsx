"use client";

// Reports — Recruitment report, split from ReportsPage.tsx.
import { useQuery } from "@tanstack/react-query";
import { TrendingUp, UserRoundCheck, Users2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { CHART, statusLabel } from "@/shared/utils/format";
import type { RecruitmentReport } from "@/modules/reports/types";
import { FunnelBars, HBarList } from "@/components/shared/ChartBars";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatCard } from "@/components/shared/StatCard";
import { Card, CardContent } from "@/components/ui/card";
import { BarsSkeleton, ExportButton, ReportGrid } from "./ReportsShared";

export function RecruitmentReport() {
  const q = useQuery({
    queryKey: ["report-recruitment"],
    queryFn: () => api.get<RecruitmentReport>("/api/v1/tenant/reports/recruitment"),
  });

  if (q.error) return <InlineErrorMessage message={q.error.message} onRetry={() => void q.refetch()} />;
  if (q.isLoading)
    return (
      <ReportGrid>
        <BarsSkeleton />
        <BarsSkeleton />
      </ReportGrid>
    );
  const data = q.data;
  if (!data) return <InlineErrorMessage message="No data returned from server." onRetry={() => void q.refetch()} />;

  const avgTimeToHire = data.timeToHire.length
    ? Math.round((data.timeToHire.reduce((s, t) => s + t.days, 0) / data.timeToHire.length) * 10) / 10
    : 0;

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <h2 className="text-sm font-semibold">Hiring funnel and speed</h2>
        <ExportButton url="/api/v1/tenant/reports/recruitment?format=csv" filename="recruitment-report.csv" />
      </div>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        <StatCard
          label="Candidates in funnel"
          value={data.funnel.filter((f) => f.stage !== "HIRED" && f.stage !== "REJECTED").reduce((s, f) => s + f.count, 0)}
          icon={Users2}
          iconClassName="text-primary"
        />
        <StatCard label="Hires (all time)" value={data.funnel.find((f) => f.stage === "HIRED")?.count ?? 0} icon={UserRoundCheck} iconClassName="text-primary" />
        <StatCard label="Avg. time-to-hire" value={`${avgTimeToHire}d`} icon={TrendingUp} iconClassName="text-info" />
      </div>

      <ReportGrid>
        <Card className="shadow-xs">
          <CardContent className="p-5">
            <p className="text-sm font-medium">Candidate funnel</p>
            <p className="mt-1 text-xs text-muted-foreground">All candidates by current stage.</p>
            <div className="mt-4">
              {data.funnel.length === 0 ? (
                <EmptyState title="No candidates yet" description="Candidates will appear once applications are received." className="border-0 bg-transparent" />
              ) : (
                <FunnelBars data={data.funnel} />
              )}
            </div>
          </CardContent>
        </Card>
        <div className="space-y-4">
          <Card className="shadow-xs">
            <CardContent className="p-5">
              <p className="text-sm font-medium">Candidate sources</p>
              <div className="mt-4">
                <HBarList data={data.sources.map((s) => ({ name: statusLabel(s.source), count: s.count }))} labelWidth="w-24" color={CHART.secondary} />
              </div>
            </CardContent>
          </Card>
          {data.timeToHire.length > 0 && (
            <Card className="shadow-xs">
              <CardContent className="p-5">
                <p className="text-sm font-medium">Time-to-hire by opening</p>
                <ul className="mt-3 space-y-2">
                  {data.timeToHire.map((t) => (
                    <li key={t.jobTitle} className="flex items-center justify-between gap-3 text-sm">
                      <span className="truncate">{t.jobTitle}</span>
                      <span className="shrink-0 font-semibold tabular-nums">{t.days}d</span>
                    </li>
                  ))}
                </ul>
                <p className="mt-3 text-xs text-muted-foreground">Days from application to hire.</p>
              </CardContent>
            </Card>
          )}
        </div>
      </ReportGrid>

      {data.timeToHire.length === 0 && (
        <EmptyState title="No hires yet" description="Time-to-hire appears once candidates move to Hired." />
      )}
    </div>
  );
}
