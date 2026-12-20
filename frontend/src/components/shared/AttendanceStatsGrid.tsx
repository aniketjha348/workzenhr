"use client";

// ERP AttendanceStatsGrid (ported from @erp/common): six-tile attendance
// summary band (total/present/absent/late/excused/rate ring).

import { ProgressRing } from "@/components/shared/ProgressRing";
import { cn } from "@/shared/utils/cn";

export interface AttendanceStatsGridProps {
  stats: {
    total: number;
    present: number;
    absent: number;
    late: number;
    excused?: number;
    /** Optional "On leave" tile (HRMS extension to the ERP grid). */
    onLeave?: number;
    rate: number;
  };
  className?: string;
}

function StatTile({
  value,
  label,
  tone = "default",
}: {
  value: string | number;
  label: string;
  tone?: "default" | "success" | "danger" | "warning" | "info";
}) {
  const toneValue = {
    default: "text-foreground",
    success: "text-success",
    danger: "text-danger",
    warning: "text-warning",
    info: "text-info",
  }[tone];
  return (
    <div className="rounded-lg border border-border bg-card p-4 text-center">
      <p className={cn("text-2xl font-bold tabular-nums", toneValue)}>{value}</p>
      <p className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">{label}</p>
    </div>
  );
}

export function AttendanceStatsGrid({ stats, className }: AttendanceStatsGridProps) {
  return (
    <div className={cn("grid grid-cols-2 gap-3 md:grid-cols-3 lg:grid-cols-6", className)}>
      <StatTile value={stats.total} label="Total" />
      <StatTile value={stats.present} label="Present" tone="success" />
      <StatTile value={stats.absent} label="Absent" tone="danger" />
      <StatTile value={stats.late} label="Late" tone="warning" />
      {stats.excused !== undefined && <StatTile value={stats.excused} label="Excused" tone="info" />}
      {stats.onLeave !== undefined && <StatTile value={stats.onLeave} label="On leave" tone="info" />}
      <div className="flex items-center justify-center gap-3 rounded-lg border border-border bg-card p-4">
        <ProgressRing value={stats.rate} size={48} showValue={false} colorClassName="stroke-success" ariaLabel="Attendance rate" />
        <div>
          <p className="text-lg font-bold tabular-nums">{stats.rate.toFixed(1)}%</p>
          <p className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">Rate</p>
        </div>
      </div>
    </div>
  );
}
