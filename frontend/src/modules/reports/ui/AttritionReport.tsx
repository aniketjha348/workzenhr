"use client";

// Reports — Attrition report, split from ReportsPage.tsx.
import { Suspense } from "react";
import { useQuery } from "@tanstack/react-query";
import { TrendingDown, UserRoundCheck, Users2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { CHART } from "@/shared/utils/format";
import type { AttritionReport } from "@/modules/reports/types";
import { ChartCard } from "@/components/shared/ChartCard";
import { HBarList } from "@/components/shared/ChartBars";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { EmptyState } from "@/components/shared/EmptyState";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { StatCard } from "@/components/shared/StatCard";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { BarsSkeleton, ChartFallback, ExportButton, ReportGrid, SimpleBarChart, monthLabel } from "./ReportsShared";

export function AttritionReport() {
  const q = useQuery({
    queryKey: ["report-attrition"],
    queryFn: () => api.get<AttritionReport>("/api/v1/tenant/reports/attrition"),
  });

  if (q.error) return <InlineErrorMessage message={q.error.message} onRetry={() => void q.refetch()} />;
  if (q.isLoading)
    return (
      <div className="space-y-6">
        <KpiSkeleton count={4} className="sm:grid-cols-2 lg:grid-cols-4" />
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
        <h2 className="text-sm font-semibold">Exits over the last 12 months</h2>
        <ExportButton url="/api/v1/tenant/reports/attrition?format=csv" filename="attrition-report.csv" />
      </div>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatCard label="Exits (12 months)" value={data.summary.exits12m} icon={TrendingDown} iconClassName="text-danger" />
        <StatCard label="Avg. tenure" value={`${data.summary.avgTenureMonths} mo`} icon={UserRoundCheck} iconClassName="text-primary" />
        <StatCard
          label="Top attrition dept"
          value={data.byDepartment.slice().sort((a, b) => b.exits - a.exits)[0]?.name ?? "—"}
          icon={Users2}
          iconClassName="text-warning"
        />
        <StatCard
          label="Departments hit"
          value={data.byDepartment.filter((d) => d.exits > 0).length}
          icon={Users2}
          iconClassName="text-info"
        />
      </div>

      <ReportGrid>
        <ChartCard title="Exits per month" subtitle="Trailing 12 months" height={240} aria-label="Bar chart showing monthly exits over the trailing 12 months">
          {chartData.length === 0 ? (
            <EmptyState title="No attrition data" description="Exit records will appear once employees leave." className="h-full border-0 bg-transparent" />
          ) : (
            <>
              <Suspense fallback={<ChartFallback />}>
                <SimpleBarChart
                  data={chartData}
                  series={[{ key: "exits", name: "Exits", color: CHART.quaternary }]}
                />
              </Suspense>
              <div className="sr-only">
                <table>
                  <caption>Exits per month</caption>
                  <thead>
                    <tr>
                      <th scope="col">Month</th>
                      <th scope="col">Exits</th>
                    </tr>
                  </thead>
                  <tbody>
                    {chartData.map((d) => (
                      <tr key={d.label}>
                        <td>{d.label}</td>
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
            <CardTitle className="text-sm font-semibold">Exits by department</CardTitle>
            <p className="text-xs text-muted-foreground">Where attrition is concentrated.</p>
          </CardHeader>
          <CardContent className="pt-4">
            <HBarList data={data.byDepartment.map((d) => ({ name: d.name, count: d.exits }))} color={CHART.quaternary} />
          </CardContent>
        </Card>
      </ReportGrid>
    </div>
  );
}
