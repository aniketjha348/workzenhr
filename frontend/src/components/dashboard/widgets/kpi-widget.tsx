"use client";

// KPIWidget (Task C3): one metric on the A3 KPICard (StatCard shell +
// Sparkline trend). Config mirrors C1 KpiWidgetConfig (unit/decimals/
// showTrend) as props; the caller owns fetching (C4 page query) and
// passes `value`/`trend` down — this widget fetches nothing.
//
// A3-M4 non-finite guard: trend points are sanitized via
// sanitizeNumericSeries (finite numbers only); dropped points are
// counted into BOTH the sparkline aria-label (KPICard trendLabel) and a
// visible footer note. A non-finite `value` (NaN/±Infinity) renders the
// "—" placeholder — never the literal. `value` undefined/null derives
// the empty state; an explicit `empty` prop forces it.

import type { ReactNode } from "react";
import type { LucideIcon } from "lucide-react";

import { useEmbeddedSurface } from "@/components/shared/card-context";
import { KPICard } from "@/components/shared/KPICard";
import { cn } from "@/shared/utils/cn";
import type { WidgetGridConfig } from "@/lib/widgets/types";

import {
  WidgetShell,
  WidgetStateView,
  hasWidgetState,
  widgetMinHeight,
  type WidgetStateProps,
} from "./widget-shell";
import { formatMetricValue, sanitizeNumericSeries } from "./widget-utils";

export interface KPIWidgetProps extends WidgetStateProps {
  /** Metric label (KPICard label + shell aria-label). */
  title: string;
  icon?: LucideIcon;
  /** Metric value: finite number, numeric string, or display string. */
  value?: number | string | null;
  /** C1 KpiWidgetConfig.unit — suffix joined by formatMetricValue. */
  unit?: string;
  /** C1 KpiWidgetConfig.decimals — fixed fraction digits. */
  decimals?: number;
  hint?: ReactNode;
  /** Raw trend series; non-finite points are dropped + counted (M4). */
  trend?: readonly unknown[];
  /** Render the sparkline when a trend is supplied. Default true. */
  showTrend?: boolean;
  /** Drill-down: makes the card a button (plan C3 KPI). */
  onSelect?: () => void;
  /** C1 grid footprint; only minH is read (standalone min-height). */
  gridConfig?: WidgetGridConfig;
  className?: string;
}

export function KPIWidget({
  title,
  icon,
  value,
  unit,
  decimals,
  hint,
  trend,
  showTrend = true,
  onSelect,
  loading,
  empty,
  error,
  onRetry,
  emptyTitle,
  emptyDescription,
  gridConfig,
  className,
}: KPIWidgetProps) {
  const isEmbedded = useEmbeddedSurface();
  const isEmpty = empty === true || value === undefined || value === null;
  const showState = hasWidgetState({ loading, error, empty: isEmpty });

  if (showState) {
    return (
      <WidgetShell
        title={title}
        icon={icon}
        gridConfig={gridConfig}
        fallbackMinRows={2}
        className={className}
      >
        <WidgetStateView
          title={title}
          loading={loading}
          error={error}
          onRetry={onRetry}
          empty={isEmpty}
          emptyTitle={emptyTitle}
          emptyDescription={emptyDescription}
        />
      </WidgetShell>
    );
  }

  const { values: trendValues, dropped } = sanitizeNumericSeries(trend);
  const effectiveTrend = showTrend ? trendValues : undefined;
  const trendLabel =
    effectiveTrend !== undefined && effectiveTrend.length >= 2
      ? `Trend: ${effectiveTrend[0]} to ${effectiveTrend[effectiveTrend.length - 1]} over ${effectiveTrend.length} points` +
        (dropped > 0 ? ` (${dropped} missing values omitted)` : "")
      : undefined;

  const notes: string[] = [];
  if (dropped > 0) notes.push(`${dropped} missing values omitted from trend`);
  const formatted = formatMetricValue(value, { decimals, unit });
  if (formatted === "—") notes.push("Value unavailable");

  return (
    <div
      style={isEmbedded ? undefined : { minHeight: widgetMinHeight(gridConfig, 2) }}
      className={cn(isEmbedded && "h-full", className)}
    >
      <KPICard
        label={title}
        value={formatted}
        hint={hint}
        icon={icon}
        trend={effectiveTrend}
        trendLabel={trendLabel}
        onClick={onSelect}
        footer={notes.length > 0 ? <span>{notes.join(", ")}</span> : undefined}
        className="h-full"
      />
    </div>
  );
}
