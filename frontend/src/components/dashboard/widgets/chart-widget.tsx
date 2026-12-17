"use client";

// ChartWidget (Task C3): A3 ChartCard shell + the shared recharts
// composites (components/shared/Charts.tsx — recharts v2, palette via
// CHART CSS vars). Series config mirrors C1 ChartWidgetConfig:
// `chartType` line|bar|area|pie, `xKey`, and `seriesKeys` (or explicit
// `series` objects with label/color). The caller owns fetching and
// passes the complete data rows in hand; this widget fetches nothing.
//
// A3-M4 non-finite guard: every series value that is not a finite
// number (NaN/±Infinity/null/non-numeric) is gapped to null before it
// reaches recharts scales, and the dropped count is reported in the
// chart region's aria-label + an sr-only note — never silently.
//
// Export (E12/P13): `exportSlot` lands in the ChartCard header, or
// `exportable` wires the built-in ExportButton over the SAME complete
// rows rendered here (chart data is always the full in-hand series, so
// the complete-rows contract holds; expectedTotal guards dev misuse).
// Print format is window.print via .print-root — no PDF generator.

import { useId, type ReactNode } from "react";

import {
  GradientAreaChart,
  SeriesPieChart,
  SimpleBarChart,
  SimpleLineChart,
  type ChartSeries,
} from "@/components/shared/Charts";
import { ChartCard } from "@/components/shared/ChartCard";
import { ExportButton } from "@/components/export/export-button";
import type { ExportFormat } from "@/lib/export/export-service";
import { CHART } from "@/shared/utils/format";
import type { ChartType, WidgetGridConfig } from "@/lib/widgets/types";

import {
  WidgetShell,
  WidgetStateView,
  hasWidgetState,
  type WidgetStateProps,
} from "./widget-shell";
import { isFiniteNumber } from "./widget-utils";

export interface ChartWidgetSeries {
  key: string;
  label?: string;
  color?: string;
}

/** One chart row: the x category plus one value per series key. */
export type ChartWidgetDataPoint = Record<string, unknown>;

export interface ChartWidgetProps extends WidgetStateProps {
  title: string;
  subtitle?: string;
  /** C1 ChartWidgetConfig.chartType. */
  chartType: ChartType;
  data: readonly ChartWidgetDataPoint[];
  /** Category key on each row. Default "label". */
  xKey?: string;
  /** Explicit series (label/color win over palette cycling). */
  series?: readonly ChartWidgetSeries[];
  /** C1 convenience: series keys only, labels/colors derived. */
  seriesKeys?: readonly string[];
  action?: ReactNode;
  exportSlot?: ReactNode;
  /** Wire the built-in E12 ExportButton over `data` in the header. */
  exportable?: boolean;
  exportFilename?: string;
  exportFormats?: readonly ExportFormat[];
  /** Complete-row guard forwarded to ExportButton (dev warn on mismatch). */
  expectedTotal?: number;
  /** C1 grid footprint; h derives the chart content height. */
  gridConfig?: WidgetGridConfig;
  className?: string;
}

function subtitledDescription(subtitle: string | undefined, dropped: number): string {
  const parts = [subtitle, dropped > 0 ? `${dropped} missing values omitted.` : undefined].filter(Boolean);
  return parts.length ? parts.join(" ") : "Chart of the provided data.";
}

function resolveSeries(
  series: readonly ChartWidgetSeries[] | undefined,
  seriesKeys: readonly string[] | undefined,
  data: readonly ChartWidgetDataPoint[],
  xKey: string,
): ChartWidgetSeries[] {
  if (series && series.length > 0) return [...series];
  if (seriesKeys && seriesKeys.length > 0) return seriesKeys.map((key) => ({ key }));
  // Infer: numeric keys of the first row other than the x key.
  const first = data.find((row) => typeof row === "object" && row !== null);
  if (!first) return [];
  return Object.keys(first)
    .filter((key) => key !== xKey && isFiniteNumber(first[key]))
    .map((key) => ({ key }));
}

export function ChartWidget({
  title,
  subtitle,
  chartType,
  data,
  xKey = "label",
  series,
  seriesKeys,
  action,
  exportSlot,
  exportable,
  exportFilename,
  exportFormats,
  expectedTotal,
  loading,
  empty,
  error,
  onRetry,
  emptyTitle,
  emptyDescription,
  gridConfig,
  className,
}: ChartWidgetProps) {
  const reactId = useId().replace(/[^a-zA-Z0-9_-]/g, "");
  const resolvedSeries = resolveSeries(series, seriesKeys, data, xKey);

  // M4 sanitize: non-finite series values gap to null; count every drop.
  let dropped = 0;
  let finitePoints = 0;
  const sanitized: ChartWidgetDataPoint[] = [];
  for (const row of data) {
    if (typeof row !== "object" || row === null) {
      dropped += 1;
      continue;
    }
    const clean: ChartWidgetDataPoint = { ...row };
    for (const s of resolvedSeries) {
      const raw = row[s.key];
      if (isFiniteNumber(raw)) {
        finitePoints += 1;
        clean[s.key] = raw;
      } else {
        dropped += 1;
        clean[s.key] = null;
      }
    }
    sanitized.push(clean);
  }

  // Pie needs positive finite slices (pie only — computing this for
  // other chart types would double-count the M4 drops above). Finite
  // but <= 0 slices are excluded here and counted as missing; nulls
  // were already counted during sanitization.
  const pieSeries = resolvedSeries[0];
  const pieData =
    chartType === "pie" && pieSeries
      ? sanitized.filter((row) => {
          const v = row[pieSeries.key];
          if (isFiniteNumber(v) && v > 0) return true;
          if (isFiniteNumber(v)) dropped += 1;
          return false;
        })
      : sanitized;

  const isEmpty =
    empty === true ||
    sanitized.length === 0 ||
    finitePoints === 0 ||
    (chartType === "pie" && pieData.length === 0);
  const showState = hasWidgetState({ loading, error, empty: isEmpty });

  if (showState) {
    return (
      <WidgetShell
        title={title}
        subtitle={subtitle}
        gridConfig={gridConfig}
        fallbackMinRows={3}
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

  const chartSeries: ChartSeries[] = resolvedSeries.map((s, i) => ({
    key: s.key,
    name: s.label ?? s.key,
    color: s.color ?? CHART.series[i % CHART.series.length],
  }));

  const height = gridConfig ? Math.min(360, Math.max(180, gridConfig.h * 80 - 110)) : 260;

  const exportColumns = [
    { key: xKey, label: xKey },
    ...resolvedSeries.map((s) => ({ key: s.key, label: s.label ?? s.key })),
  ];
  const resolvedExportSlot = (
    <>
      {exportable && (
        <ExportButton<ChartWidgetDataPoint>
          rows={sanitized}
          columns={exportColumns}
          filename={exportFilename ?? title}
          formats={exportFormats}
          expectedTotal={expectedTotal ?? sanitized.length}
          label="Export"
        />
      )}
      {exportSlot}
    </>
  );

  const ariaNote =
    dropped > 0 ? `${title} chart. ${dropped} missing values omitted.` : `${title} chart.`;

  return (
    <ChartCard
      title={title}
      subtitle={subtitle}
      action={action}
      exportSlot={exportable || exportSlot ? resolvedExportSlot : undefined}
      footer={dropped > 0 ? <p className="text-2xs text-muted-foreground">{dropped} missing values omitted from chart.</p> : undefined}
      height={height}
      className={className}
    >
      <div data-widget-chart role="region" aria-label={ariaNote} className="h-full">
        {dropped > 0 && (
          <span className="sr-only">{dropped} missing values omitted from chart.</span>
        )}
        {chartType === "line" && (
          <SimpleLineChart
            data={sanitized}
            xKey={xKey}
            series={chartSeries}
            label={`${title} chart`}
            description={subtitledDescription(subtitle, dropped)}
            xLabel={xKey}
          />
        )}
        {chartType === "bar" && (
          <SimpleBarChart
            data={sanitized}
            xKey={xKey}
            series={chartSeries}
            label={`${title} chart`}
            description={subtitledDescription(subtitle, dropped)}
            xLabel={xKey}
          />
        )}
        {chartType === "area" && (
          <GradientAreaChart
            data={sanitized}
            xKey={xKey}
            series={chartSeries}
            gradientId={`chart-${reactId}`}
            label={`${title} chart`}
            description={subtitledDescription(subtitle, dropped)}
            xLabel={xKey}
          />
        )}
        {chartType === "pie" && pieSeries && (
          <SeriesPieChart
            data={pieData}
            dataKey={pieSeries.key}
            nameKey={xKey}
            innerRadius="0%"
            outerRadius="80%"
            label={`${title} chart`}
            description={subtitledDescription(subtitle, dropped)}
            xLabel={xKey}
            valueLabel={pieSeries.label ?? pieSeries.key}
          />
        )}
      </div>
    </ChartCard>
  );
}
