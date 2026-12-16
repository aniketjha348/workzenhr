"use client";

// Reports — Attendance report, split from ReportsPage.tsx.
import { Suspense, useMemo } from "react";
import { useQuery } from "@tanstack/react-query";
import { CalendarCheck, CalendarDays, TrendingUp } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { CHART, fmtMinutes } from "@/shared/utils/format";
import type { AttendanceReport } from "@/modules/reports/types";
import { ChartCard } from "@/components/shared/ChartCard";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { EmptyState } from "@/components/shared/EmptyState";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { StatCard } from "@/components/shared/StatCard";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { ChartFallback, ExportButton, SimpleLineChart, monthLabel } from "./ReportsShared";

const ATTENDANCE_BY_EMPLOYEE_COLUMNS: Column<AttendanceReport["byEmployee"][number]>[] = [
  { key: "name", header: "Employee", render: (r) => <span className="font-medium">{r.name}</span> },
  { key: "present", header: "Present" },
  { key: "late", header: "Late" },
  { key: "absent", header: "Absent" },
  { key: "onLeave", header: "On leave" },
  { key: "ot", header: "Overtime", render: (r) => fmtMinutes(r.overtimeMinutes) },
];

export function AttendanceReport({
  from,
  to,
  onFromChange,
  onToChange,
}: {
  from: string;
  to: string;
  onFromChange: (value: string) => void;
  onToChange: (value: string) => void;
}) {

  const q = useQuery({
    queryKey: ["report-attendance", from, to],
    queryFn: () => api.get<AttendanceReport>(`/api/v1/tenant/reports/attendance?from=${from}&to=${to}`),
    enabled: from <= to,
  });

  const chartData = useMemo(
    () => (q.data?.chart ?? []).map((d) => ({ ...d, label: monthLabel(d.date) })),
    [q.data]
  );

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div className="flex flex-wrap items-end gap-3">
          <div className="space-y-1.5">
            <Label htmlFor="reports-from" className="text-xs text-muted-foreground">From</Label>
            <Input id="reports-from" type="date" value={from} onChange={(e) => onFromChange(e.target.value)} className="h-9 bg-card max-sm:min-h-11" />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="reports-to" className="text-xs text-muted-foreground">To</Label>
            <Input id="reports-to" type="date" value={to} onChange={(e) => onToChange(e.target.value)} className="h-9 bg-card max-sm:min-h-11" />
          </div>
          {from > to && <p className="pb-2 text-xs text-danger">"From" must be before "to".</p>}
        </div>
        <ExportButton url={`/api/v1/tenant/reports/attendance?format=csv&from=${from}&to=${to}`} filename="attendance-report.csv" />
      </div>

      {q.error ? (
        <InlineErrorMessage message={q.error.message} onRetry={() => void q.refetch()} />
      ) : q.isLoading ? (
        <KpiSkeleton count={5} />
      ) : q.data ? (
        <>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
            <StatCard label="Present days" value={q.data.summary.presentDays} icon={CalendarCheck} iconClassName="text-primary" />
            <StatCard label="Late marks" value={q.data.summary.lateDays} icon={CalendarDays} iconClassName="text-warning" />
            <StatCard label="Absent days" value={q.data.summary.absentDays} icon={CalendarDays} iconClassName="text-danger" />
            <StatCard label="On leave" value={q.data.summary.onLeaveDays} icon={CalendarDays} iconClassName="text-info" />
            <StatCard label="Overtime" value={fmtMinutes(q.data.summary.overtimeMinutes)} icon={TrendingUp} iconClassName="text-primary" />
          </div>

          <ChartCard title="Attendance rate" subtitle={`Share of employees present per day · ${from} to ${to}`} height={260} aria-label="Line chart showing present percentage per day over the selected date range">
            {chartData.length === 0 ? (
              <EmptyState title="No attendance data" description="Attendance rate will appear once the date range has records." className="border-0 bg-transparent h-full" />
            ) : (
              <>
                <Suspense fallback={<ChartFallback />}>
                  <SimpleLineChart
                    data={chartData}
                    series={[{ key: "presentPct", name: "Present", color: CHART.primary }]}
                    yDomain={[0, 100]}
                    yUnit="%"
                    tooltipFormatter={(v) => [`${v}%`, "Present"]}
                  />
                </Suspense>
                <div className="sr-only" aria-live="polite">
                  <table>
                    <caption>Attendance rate data</caption>
                    <thead>
                      <tr>
                        <th scope="col">Date</th>
                        <th scope="col">Present %</th>
                      </tr>
                    </thead>
                    <tbody>
                      {chartData.map((d) => (
                        <tr key={d.label}>
                          <td>{d.label}</td>
                          <td>{d.presentPct}%</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </>
            )}
          </ChartCard>

          <section className="space-y-3">
            <h2 className="text-sm font-semibold">By employee</h2>
            <DataTable
              columns={ATTENDANCE_BY_EMPLOYEE_COLUMNS}
              rows={q.data.byEmployee}
              rowKey={(r) => r.employeeId}
              emptyTitle="No attendance in this range"
              compact
            />
          </section>
        </>
      ) : null}
    </div>
  );
}
