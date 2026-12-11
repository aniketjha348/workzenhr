"use client";

// Dashboard — attendance trend + department chart row, split from DashboardPage.tsx.
import { Suspense } from "react";
import { ChartCard } from "@/components/shared/ChartCard";
import { EmptyState } from "@/components/shared/EmptyState";
import { CHART, fmtDate } from "@/shared/utils/format";
import { ChartFallback, SeriesPieChart, StackedAreaChart, shortDay } from "./DashboardShared";
import type { OverviewDTO } from "./DashboardShared";

export function DashboardCharts({ data }: { data: OverviewDTO }) {
  return (
    <div className="grid gap-4 lg:grid-cols-3">
      <ChartCard title="Attendance trend" subtitle="Last 14 days · present / absent / on leave" className="lg:col-span-2" aria-label="Stacked area chart showing present, on leave, and absent counts over the last 14 days">
        {data.attendanceTrend.length === 0 ? (
          <EmptyState title="No attendance data" description="Attendance records will appear here once employees mark attendance." className="border-0 bg-transparent h-full" />
        ) : (
          <>
            <Suspense fallback={<ChartFallback />}>
              <StackedAreaChart
                data={data.attendanceTrend}
                xKey="date"
                xTickFormatter={shortDay}
                tooltipLabelFormatter={(d) => fmtDate(String(d))}
                series={[
                  { key: "present", name: "Present", color: CHART.primary },
                  { key: "onLeave", name: "On leave", color: CHART.secondary },
                  { key: "absent", name: "Absent", color: CHART.quaternary },
                ]}
              />
            </Suspense>
            <div className="sr-only" aria-live="polite">
              <table>
                <caption>Attendance trend data</caption>
                <thead>
                  <tr>
                    <th scope="col">Date</th>
                    <th scope="col">Present</th>
                    <th scope="col">On leave</th>
                    <th scope="col">Absent</th>
                  </tr>
                </thead>
                <tbody>
                  {data.attendanceTrend.map((d) => (
                    <tr key={d.date}>
                      <td>{shortDay(d.date)}</td>
                      <td>{d.present}</td>
                      <td>{d.onLeave}</td>
                      <td>{d.absent}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </>
        )}
      </ChartCard>

      <ChartCard title="People by department" subtitle="Active employees per department">
        {data.deptDistribution.length === 0 ? (
          <EmptyState title="No departments yet" description="Add departments to see the distribution." className="border-0 bg-transparent" />
        ) : (
          <div className="flex h-full flex-col">
            <div className="min-h-0 flex-1">
              <Suspense fallback={<ChartFallback />}>
                <SeriesPieChart
                  data={data.deptDistribution}
                  dataKey="count"
                  nameKey="name"
                  innerRadius="58%"
                  outerRadius="82%"
                  tooltipFormatter={(value, name) => [`${value} people`, name]}
                />
              </Suspense>
            </div>
            <ul className="mt-2 flex flex-wrap gap-x-4 gap-y-1">
              {data.deptDistribution.map((d, i) => (
                <li key={d.name} className="flex items-center gap-1.5 text-xs text-muted-foreground">
                  <span
                    className="h-2 w-2 shrink-0 rounded-full"
                    style={{ backgroundColor: CHART.series[i % CHART.series.length] }}
                  />
                  {d.name} <span className="font-medium text-foreground">{d.count}</span>
                </li>
              ))}
            </ul>
          </div>
        )}
      </ChartCard>
    </div>
  );
}
