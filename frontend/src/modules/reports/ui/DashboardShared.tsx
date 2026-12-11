"use client";

// Dashboard — shared pieces (lazy charts, overview DTO, day helper).
// Split from DashboardPage.tsx.
import { lazy } from "react";
import type { AuditLogDTO } from "@/modules/platform-admin/types";
import type { HolidayDTO } from "@/modules/attendance/types";
import type { LeaveRequestDTO, WhosOutEntryDTO } from "@/modules/leave/types";

// Recharts is heavy (~170KB compressed with d3/lodash): load chart
// composites lazily so the dashboard shell/KPIs paint before charts.
export const StackedAreaChart = lazy(() =>
  import("@/components/shared/Charts").then((m) => ({ default: m.StackedAreaChart })),
);
export const SeriesPieChart = lazy(() =>
  import("@/components/shared/Charts").then((m) => ({ default: m.SeriesPieChart })),
);
export const DonutChart = lazy(() =>
  import("@/components/shared/Charts").then((m) => ({ default: m.DonutChart })),
);
export function ChartFallback({ className }: { className?: string }) {
  return <div className={className ? `${className} w-full animate-pulse rounded-md bg-muted/40` : "h-full w-full animate-pulse rounded-md bg-muted/40"} aria-hidden />;
}

export interface OverviewDTO {
  kpis: {
    totalEmployees: number;
    presentToday: number;
    absentToday: number;
    onLeaveToday: number;
    pendingApprovals: number;
    openPositions: number;
  };
  attendanceTrend: { date: string; present: number; absent: number; onLeave: number }[];
  deptDistribution: { name: string; count: number }[];
  upcomingBirthdays: { employeeId: string; name: string; date: string; turning: number }[];
  upcomingAnniversaries: { employeeId: string; name: string; date: string; years: number }[];
  pendingLeaveRequests: LeaveRequestDTO[];
  recentActivities: AuditLogDTO[];
  recruitmentSnapshot: { openJobs: number; activeCandidates: number; interviewsThisWeek: number };
  whosOut: WhosOutEntryDTO[];
  whosOutTotal: number;
  upcomingHolidays: HolidayDTO[];
}

export const shortDay = (dateStr: string) =>
  new Date(`${dateStr}T00:00:00`).toLocaleDateString("en-IN", { day: "2-digit", month: "short" });
