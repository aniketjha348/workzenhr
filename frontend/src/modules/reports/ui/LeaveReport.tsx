"use client";

// Reports — Leave report, split from ReportsPage.tsx.
import { Suspense, useMemo } from "react";
import { useQuery } from "@tanstack/react-query";
import { CalendarCheck, CalendarDays, TrendingUp } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { CHART } from "@/shared/utils/format";
import type { LeaveReport } from "@/modules/reports/types";
import { ChartCard } from "@/components/shared/ChartCard";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { EmptyState } from "@/components/shared/EmptyState";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { StatCard } from "@/components/shared/StatCard";
import { Card, CardContent } from "@/components/ui/card";
import { Label } from "@/components/ui/label";
import { ChartFallback, ExportButton, ReportGrid, SimpleBarChart, shortMonth } from "./ReportsShared";

const LEAVE_BY_TYPE_COLUMNS: Column<LeaveReport["byType"][number]>[] = [
  { key: "name", header: "Type", render: (t) => <span className="font-medium">{t.name}</span> },
  { key: "requests", header: "Requests" },
  { key: "days", header: "Days" },
];

export function LeaveReport({ year, onYearChange }: { year: string; onYearChange: (value: string) => void }) {
  const currentYear = new Date().getFullYear();

  const q = useQuery({
    queryKey: ["report-leave", year],
    queryFn: () => api.get<LeaveReport>(`/api/v1/tenant/reports/leave?year=${year}`),
  });

  const chartData = useMemo(
    () => (q.data?.byMonth ?? []).map((m) => ({ ...m, label: shortMonth(m.month) })),
    [q.data]
  );
  const totalDays = q.data?.byType.reduce((s, t) => s + t.days, 0) ?? 0;
  const totalRequests = q.data?.byType.reduce((s, t) => s + t.requests, 0) ?? 0;

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div className="space-y-1.5">
          <Label id="leave-report-year-label" className="text-xs text-muted-foreground">Year</Label>
          <div role="group" aria-labelledby="leave-report-year-label" className="flex min-h-9 h-auto items-center gap-1 rounded-lg bg-muted p-[3px]">
            {[currentYear, currentYear - 1, currentYear - 2].map((y) => (
              <button
                key={y}
                aria-pressed={year === String(y)} onClick={() => onYearChange(String(y))}
                className={`h-full rounded-md px-3 text-sm font-medium transition-colors ${
                  year === String(y) ? "bg-background text-foreground shadow-xs" : "text-muted-foreground hover:text-foreground"
                }`}
              >
                {y}
              </button>
            ))}
          </div>
        </div>
        <ExportButton url={`/api/v1/tenant/reports/leave?format=csv&year=${year}`} filename="leave-report.csv" />
      </div>

      {q.error ? (
        <InlineErrorMessage message={q.error.message} onRetry={() => void q.refetch()} />
      ) : q.isLoading ? (
        <KpiSkeleton count={4} />
      ) : q.data ? (
        <>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <StatCard label="Pending approvals" value={q.data.pending} icon={CalendarDays} iconClassName="text-warning" />
            <StatCard label="Leave days taken" value={totalDays} icon={CalendarCheck} iconClassName="text-primary" />
            <StatCard label="Requests" value={totalRequests} icon={CalendarDays} iconClassName="text-primary" />
            <StatCard label="Most used type" value={q.data.byType.slice().sort((a, b) => b.days - a.days)[0]?.name ?? "—"} icon={TrendingUp} iconClassName="text-info" />
          </div>

          <ReportGrid>
            <ChartCard title="Leave days by month" subtitle={`Year ${year}`} height={240}>
              {chartData.length === 0 ? (
                <EmptyState title="No leave data" description="Leave days will appear once requests are approved." className="border-0 bg-transparent h-full" />
              ) : (
                <Suspense fallback={<ChartFallback />}>
                  <SimpleBarChart
                    data={chartData}
                    series={[{ key: "days", name: "Days", color: CHART.secondary }]}
                  />
                </Suspense>
              )}
            </ChartCard>
            <Card className="shadow-xs">
              <CardContent className="p-5">
                <p className="text-sm font-medium">Leave days by type</p>
                <div className="mt-4">
                  <DataTable
                    columns={LEAVE_BY_TYPE_COLUMNS}
                    rows={q.data.byType}
                    rowKey={(t) => t.name}
                    emptyTitle="No leave this year"
                    compact
                  />
                </div>
              </CardContent>
            </Card>
          </ReportGrid>
        </>
      ) : null}
    </div>
  );
}
