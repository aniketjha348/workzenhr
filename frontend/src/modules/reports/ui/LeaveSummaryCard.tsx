"use client";

// Dashboard — leave summary card, split from DashboardPage.tsx.
import { Suspense } from "react";
import { PieChart } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { navigate } from "@/components/layout/router.client";
import { CHART } from "@/shared/utils/format";
import type { LeaveRequestDTO } from "@/modules/leave/types";
import { ChartFallback, DonutChart } from "./DashboardShared";

export function LeaveSummaryCard({ requests, canViewLeave }: { requests: LeaveRequestDTO[]; canViewLeave: boolean }) {
  const byType = new Map<string, number>();
  for (const r of requests) byType.set(r.leaveTypeName, (byType.get(r.leaveTypeName) ?? 0) + r.days);
  const entries = Array.from(byType, ([name, value]) => ({ name, value }));
  const data = entries.length
    ? entries.map((e, i) => ({ ...e, color: CHART.series[i % CHART.series.length] }))
    : [{ name: "No pending requests", value: 1, color: CHART.muted }];
  return (
    <Card className="h-full gap-0 rounded-lg p-5">
      <CardHeader className="flex flex-row items-start justify-between space-y-0 px-0 pb-4">
        <div>
          <CardTitle as="h3" className="flex items-center gap-2 text-base font-semibold">
            <PieChart className="h-5 w-5 shrink-0 text-primary" aria-hidden="true" />
            Pending leave breakdown
          </CardTitle>
          <p className="mt-1 text-sm text-muted-foreground">Queued requests by type</p>
        </div>
        {canViewLeave && (
          <Button type="button" variant="link" size="sm" data-compact="" className="h-auto p-0 text-xs" onClick={() => navigate("/app/leave")}>
            View details
          </Button>
        )}
      </CardHeader>
      <CardContent className="px-0">
        <div className="flex items-center gap-4">
          <div className="relative h-28 w-28 shrink-0">
            <Suspense fallback={<ChartFallback />}>
              <DonutChart
                data={data}
                label={`Pending leave breakdown: ${requests.reduce((sum, r) => sum + r.days, 0)} days pending across ${entries.length} leave ${entries.length === 1 ? "type" : "types"}.`}
              />
            </Suspense>
            <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center">
              <span className="text-xl font-semibold tabular-nums">{requests.reduce((sum, r) => sum + r.days, 0)}</span>
              <span className="text-xs text-muted-foreground">days pending</span>
            </div>
          </div>
          <ul className="min-w-0 flex-1 space-y-1.5">
            {entries.length === 0 ? (
              <li className="text-xs text-muted-foreground">No pending leave requests.</li>
            ) : (
              entries.map((e, i) => (
                <li key={e.name} className="flex items-center justify-between gap-2 text-xs">
                  <span className="flex min-w-0 items-center gap-1.5 text-muted-foreground">
                    <span className="h-2 w-2 shrink-0 rounded-full" style={{ backgroundColor: CHART.series[i % CHART.series.length] }} />
                    <span className="truncate">{e.name}</span>
                  </span>
                  <span className="font-medium tabular-nums">{e.value}</span>
                </li>
              ))
            )}
          </ul>
        </div>
      </CardContent>
    </Card>
  );
}
