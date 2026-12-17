"use client";

// Dashboard — attendance overview card, split from DashboardPage.tsx.
import { Suspense } from "react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { CHART } from "@/shared/utils/format";
import { ChartFallback, DonutChart } from "./DashboardShared";
import type { OverviewDTO } from "./DashboardShared";

export function AttendanceTodayCard({ kpis }: { kpis: OverviewDTO["kpis"] }) {
  const slices = [
    { name: "Present", value: kpis.presentToday, color: CHART.primary },
    { name: "On leave", value: kpis.onLeaveToday, color: CHART.secondary },
    { name: "Absent", value: kpis.absentToday, color: CHART.quaternary },
  ].filter((s) => s.value > 0);
  const data = slices.length ? slices : [{ name: "No records", value: 1, color: CHART.muted }];
  const pct = kpis.totalEmployees > 0 ? Math.round((kpis.presentToday / kpis.totalEmployees) * 100) : 0;
  return (
    <Card>
      <CardHeader className="pb-3">
        <CardTitle className="text-sm font-semibold">Attendance overview</CardTitle>
        <p className="text-xs text-muted-foreground">Present today</p>
      </CardHeader>
      <CardContent>
        <div className="flex items-center gap-4">
          <div className="relative h-28 w-28 shrink-0">
            <Suspense fallback={<ChartFallback />}>
              <DonutChart
                data={data}
                label={`Attendance overview: ${pct}% present today, ${kpis.totalEmployees} employees total.`}
              />
            </Suspense>
            <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center">
              <span className="text-xl font-semibold tabular-nums">{pct}%</span>
              <span className="text-xs text-muted-foreground">present</span>
            </div>
          </div>
          <ul className="min-w-0 flex-1 space-y-1.5">
            {slices.map((s) => (
              <li key={s.name} className="flex items-center justify-between gap-2 text-xs">
                <span className="flex items-center gap-1.5 text-muted-foreground">
                  <span className="h-2 w-2 shrink-0 rounded-full" style={{ backgroundColor: s.color }} />
                  {s.name}
                </span>
                <span className="font-medium tabular-nums">{s.value}</span>
              </li>
            ))}
            {slices.length === 0 && (
              <li className="sr-only">No records</li>
            )}
            <li className="flex items-center justify-between border-t pt-1.5 text-xs">
              <span className="text-muted-foreground">Headcount</span>
              <span className="font-medium tabular-nums">{kpis.totalEmployees}</span>
            </li>
          </ul>
        </div>
      </CardContent>
    </Card>
  );
}
