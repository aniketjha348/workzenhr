"use client";

// Reports — Attendance report, split from ReportsPage.tsx.
import { Suspense, useMemo } from "react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { CalendarCheck, CalendarDays, TrendingUp } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { CHART, fmtMinutes } from "@/shared/utils/format";
import type { AttendanceReport } from "@/modules/reports/types";
import { withQuery } from "@/modules/reports/services/reports-api";
import { ChartCard } from "@/components/shared/ChartCard";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { EmptyState } from "@/components/shared/EmptyState";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { StatCard } from "@/components/shared/StatCard";
import { shortDay } from "./DashboardShared";
import { BarsSkeleton, ChartFallback, SimpleLineChart } from "./ReportsShared";

const ATTENDANCE_BY_EMPLOYEE_COLUMNS: Column<AttendanceReport["byEmployee"][number]>[] = [
  { key: "name", header: "Employee", sortable: true, render: (r) => <span className="font-medium">{r.name}</span> },
  { key: "present", header: "Present", sortable: true },
  { key: "late", header: "Late", sortable: true },
  { key: "absent", header: "Absent", sortable: true },
  { key: "onLeave", header: "On leave", sortable: true },
  { key: "overtimeMinutes", header: "Overtime", sortable: true, render: (r) => fmtMinutes(r.overtimeMinutes) },
];

export function AttendanceReport({
  queryString = "",
  enabled = true,
}: {
  queryString?: string;
  enabled?: boolean;
}) {
  const q = useQuery({
    queryKey: ["report-attendance", queryString],
    queryFn: () => api.get<AttendanceReport>(withQuery("/api/v1/tenant/reports/attendance", queryString)),
    enabled,
    placeholderData: keepPreviousData,
  });

  const chartData = useMemo(
    () => (q.data?.chart ?? []).map((d) => ({ ...d, label: shortDay(d.date) })),
    [q.data]
  );

  return (
    <div className="space-y-6">
      {q.error ? (
        <InlineErrorMessage message={q.error.message} error={q.error} onRetry={() => void q.refetch()} />
      ) : q.isLoading ? (
        <div className="space-y-6">
          <KpiSkeleton count={5} className="sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-5" />
          <BarsSkeleton />
        </div>
      ) : q.data ? (
        <>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-5">
            <StatCard label="Present days" value={q.data.summary.presentDays} icon={CalendarCheck} iconClassName="text-primary-strong" />
            <StatCard label="Late marks" value={q.data.summary.lateDays} icon={CalendarDays} iconClassName="text-warning" />
            <StatCard label="Absent days" value={q.data.summary.absentDays} icon={CalendarDays} iconClassName="text-danger" />
            <StatCard label="On leave" value={q.data.summary.onLeaveDays} icon={CalendarDays} iconClassName="text-info" />
            <StatCard label="Overtime" value={fmtMinutes(q.data.summary.overtimeMinutes)} icon={TrendingUp} iconClassName="text-primary-strong" />
          </div>

          <ChartCard title="Attendance rate" headingLevel="h2" subtitle="Share of employees present per day · selected range" height={260} aria-label="Line chart showing present percentage per day over the selected date range">
            {chartData.length === 0 ? (
              <EmptyState title="No attendance data" description="Attendance rate will appear once the date range has records." className="h-full border-0 bg-transparent" />
            ) : (
              <>
                <Suspense fallback={<ChartFallback />}>
                  <SimpleLineChart
                    label="Attendance rate"
                    description="Percentage of employees present per day over the selected date range."
                    xLabel="Date"
                    data={chartData}
                    series={[{ key: "presentPct", name: "Present", color: CHART.primary }]}
                    yDomain={[0, 100]}
                    yUnit="%"
                    tooltipFormatter={(v) => [`${v}%`, "Present"]}
                  />
                </Suspense>
              </>
            )}
          </ChartCard>

          <section className="space-y-3">
            <h2 className="text-sm font-semibold">By employee</h2>
            <DataTable
              columns={ATTENDANCE_BY_EMPLOYEE_COLUMNS}
              rows={q.data.byEmployee}
              rowKey={(r) => r.employeeId}
              pagination
              pageSize={25}
              emptyTitle="No attendance in this range"
              compact
            />
          </section>
        </>
      ) : null}
    </div>
  );
}
