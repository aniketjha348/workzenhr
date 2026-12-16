"use client";

// Reports — Headcount report, split from ReportsPage.tsx.
import { Suspense } from "react";
import { useQuery } from "@tanstack/react-query";
import { TrendingDown, TrendingUp, UserRoundCheck, Users2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { CHART } from "@/shared/utils/format";
import type { HeadcountReport } from "@/modules/reports/types";
import { ChartCard } from "@/components/shared/ChartCard";
import { HBarList } from "@/components/shared/ChartBars";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { EmptyState } from "@/components/shared/EmptyState";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { StatCard } from "@/components/shared/StatCard";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { BarsSkeleton, ChartFallback, ExportButton, GradientAreaChart, ReportGrid, SimpleBarChart, monthLabel } from "./ReportsShared";

export function HeadcountReport() {
  const q = useQuery({
    queryKey: ["report-headcount"],
    queryFn: () => api.get<HeadcountReport>("/api/v1/tenant/reports/headcount"),
  });

  if (q.error) return <InlineErrorMessage message={q.error.message} onRetry={() => void q.refetch()} />;
  if (q.isLoading)
    return (
      <div className="space-y-6">
        <KpiSkeleton count={4} className="sm:grid-cols-2 lg:grid-cols-4" />
        <BarsSkeleton />
        <ReportGrid>
          <BarsSkeleton />
          <BarsSkeleton />
        </ReportGrid>
      </div>
    );
  const data = q.data;
  if (!data) return <InlineErrorMessage message="No data returned from server." onRetry={() => void q.refetch()} />;

  const chartData = data.chart.map((m) => ({ ...m, label: monthLabel(m.month) }));

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <h2 className="text-sm font-semibold">Headcount over the last 12 months</h2>
        <ExportButton url="/api/v1/tenant/reports/headcount?format=csv" filename="headcount-report.csv" />
      </div>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatCard label="Current headcount" value={data.summary.current} icon={Users2} iconClassName="text-primary" />
        <StatCard label="Joins this year" value={data.summary.joinsThisYear} icon={TrendingUp} iconClassName="text-primary" />
        <StatCard label="Exits this year" value={data.summary.exitsThisYear} icon={TrendingDown} iconClassName="text-danger" />
        <StatCard label="Attrition rate" value={`${data.summary.attritionRatePct}%`} icon={UserRoundCheck} iconClassName="text-warning" />
      </div>

      <ChartCard title="Headcount trend" subtitle="Month-end headcount, trailing 12 months" height={280} aria-label="Area chart showing month-end headcount over the trailing 12 months">
        {chartData.length === 0 ? (
          <EmptyState title="No headcount data" description="Headcount history will appear once employees are added." className="border-0 bg-transparent h-full" />
        ) : (
          <>
            <Suspense fallback={<ChartFallback />}>
              <GradientAreaChart
                data={chartData}
                xKey="label"
                gradientId="headcountFill"
                marginLeft={-14}
                yWidth={44}
                series={[{ key: "headcount", name: "Headcount", color: CHART.primary }]}
              />
            </Suspense>
            <div className="sr-only" aria-live="polite">
              <table>
                <caption>Headcount trend data</caption>
                <thead>
                  <tr>
                    <th scope="col">Month</th>
                    <th scope="col">Headcount</th>
                  </tr>
                </thead>
                <tbody>
                  {chartData.map((d) => (
                    <tr key={d.label}>
                      <td>{d.label}</td>
                      <td>{d.headcount}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </>
        )}
      </ChartCard>

      <ReportGrid>
        <ChartCard title="Joins vs exits" subtitle="Monthly movement" height={240} aria-label="Bar chart showing monthly joins and exits">
          {chartData.length === 0 ? (
            <EmptyState title="No movement data" description="Joins and exits will appear once employees join or leave." className="h-full border-0 bg-transparent" />
          ) : (
            <>
              <Suspense fallback={<ChartFallback />}>
                <SimpleBarChart
                  data={chartData}
                  series={[
                    { key: "joins", name: "Joins", color: CHART.primary },
                    { key: "exits", name: "Exits", color: CHART.quaternary },
                  ]}
                />
              </Suspense>
              <div className="sr-only">
                <table>
                  <caption>Joins vs exits data</caption>
                  <thead>
                    <tr>
                      <th scope="col">Month</th>
                      <th scope="col">Joins</th>
                      <th scope="col">Exits</th>
                    </tr>
                  </thead>
                  <tbody>
                    {chartData.map((d) => (
                      <tr key={d.label}>
                        <td>{d.label}</td>
                        <td>{d.joins}</td>
                        <td>{d.exits}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </>
          )}
        </ChartCard>
        <Card>
          <CardHeader className="pb-0">
            <CardTitle className="text-sm font-semibold">Headcount by department</CardTitle>
            <p className="text-xs text-muted-foreground">Current employees per department.</p>
          </CardHeader>
          <CardContent className="pt-4">
            <HBarList data={data.byDepartment} />
          </CardContent>
        </Card>
      </ReportGrid>
    </div>
  );
}
