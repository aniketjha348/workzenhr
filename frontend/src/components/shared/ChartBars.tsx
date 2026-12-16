"use client";

// WorkZen HR — pure-CSS horizontal bar charts used by recruitment analytics
// and the reports module (funnel by stage, distribution lists). Moved
// verbatim from `tenant/growth/bars.tsx` (plan §5.8 — shared primitive: two
// modules consume it, so it lands in `components/shared`).
import { CHART, statusLabel } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";

export function FunnelBars({ data, className }: { data: { stage: string; count: number }[]; className?: string }) {
  const max = Math.max(1, ...data.map((d) => d.count));
  return (
    <div className={cn("space-y-3", className)}>
      {data.map((d, i) => (
        <div key={d.stage} className="flex items-center gap-3">
          <p className="w-20 shrink-0 text-xs font-medium text-muted-foreground sm:w-24">{statusLabel(d.stage)}</p>
          <div className="h-6 min-w-8 flex-1 overflow-hidden rounded-md bg-muted/60 relative">
            <div
              className="h-full min-w-8 rounded-md"
              style={{
                width: `${Math.max(4, (d.count / max) * 100)}%`,
                backgroundColor: CHART.series[i % CHART.series.length],
              }}
            />
            <span className="absolute right-2 top-1/2 -translate-y-1/2 text-xs font-semibold tabular-nums text-foreground whitespace-nowrap">
              {d.count}
            </span>
          </div>
        </div>
      ))}
    </div>
  );
}

export function HBarList({
  data,
  labelWidth = "w-28",
  color = CHART.primary,
  emptyLabel = "No data yet",
  className,
}: {
  data: { name: string; count: number }[];
  labelWidth?: string;
  color?: string;
  emptyLabel?: string;
  className?: string;
}) {
  if (data.length === 0) return <p className="py-6 text-center text-sm text-muted-foreground">{emptyLabel}</p>;
  const max = Math.max(1, ...data.map((d) => d.count));
  return (
    <div className={cn("space-y-3", className)}>
      {data.map((d) => (
        <div key={d.name} className="flex items-center gap-3">
          <p className={cn("shrink-0 truncate text-xs font-medium text-muted-foreground", labelWidth)} title={d.name}>
            {d.name}
          </p>
          <div className="h-5 min-w-8 flex-1 overflow-hidden rounded-md bg-muted/60 relative">
            <div
              className="h-full min-w-8 rounded-md"
              style={{ width: `${Math.max(4, (d.count / max) * 100)}%`, backgroundColor: color }}
            />
            <span className="absolute right-2 top-1/2 -translate-y-1/2 text-xs font-semibold tabular-nums text-foreground whitespace-nowrap">
              {d.count}
            </span>
          </div>
        </div>
      ))}
    </div>
  );
}
