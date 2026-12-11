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
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { StatCard } from "@/components/shared/StatCard";
import { Card, CardContent } from "@/components/ui/card";
import { ChartFallback, ExportButton, GradientAreaChart, ReportGrid, SimpleBarChart, monthLabel } from "./ReportsShared";

export function HeadcountReport() {
  const q = useQuery({
    queryKey: ["report-headcount"],
    queryFn: () => api.get<HeadcountReport>("/api/v1/tenant/reports/headcount"),
  });

  if (q.error) return <InlineErrorMessage message={q.error.message} />;
  if (q.isLoading) return <KpiSkeleton count={4} />;
  const data = q.data;
  if (!data) return null;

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

      <ChartCard title="Headcount trend" subtitle="Month-end headcount, trailing 12 months" height={280}>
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
      </ChartCard>

      <ReportGrid>
        <ChartCard title="Joins vs exits" subtitle="Monthly movement" height={240}>
          <Suspense fallback={<ChartFallback />}>
            <SimpleBarChart
              data={chartData}
              series={[
                { key: "joins", name: "Joins", color: CHART.primary },
                { key: "exits", name: "Exits", color: CHART.quaternary },
              ]}
            />
          </Suspense>
        </ChartCard>
        <Card className="shadow-xs">
          <CardContent className="p-5">
            <p className="text-sm font-medium">Headcount by department</p>
            <p className="mt-1 text-xs text-muted-foreground">Current employees per department.</p>
            <div className="mt-4">
              <HBarList data={data.byDepartment} />
            </div>
          </CardContent>
        </Card>
      </ReportGrid>
    </div>
  );
}
