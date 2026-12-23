"use client";

// Shared Recharts composites, extracted so dashboard/report pages can
// React.lazy() them: recharts (~170KB compressed incl. d3/lodash) then
// loads only when a chart actually renders, not with the page shell.
// Pages pass plain data + series config; axes/tooltip styling lives here
// (identical values to the previous per-page inline charts).
//
// Accessibility (#37): every composite renders a labelled <figure> with a
// role="img" plot, passes title/desc into the Recharts <svg>, and includes a
// visually-hidden data table mirroring the plotted values so screen-reader
// users can read the numbers instead of an unnamed graphic. Donut slices are
// always named in the label + table, and the opt-in `legend` prop renders a
// visible name/value key for callers without their own legend.

import type { ReactNode } from "react";
import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Legend,
  Line,
  LineChart,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { CHART } from "@/shared/utils/format";

// Recharts paints into SVG, so these reference CSS custom properties and
// follow the theme (and the tenant brand) with no JS colour resolution.
const TOOLTIP_STYLE = {
  borderRadius: 8,
  border: "1px solid var(--border)",
  background: "var(--popover)",
  color: "var(--popover-foreground)",
  fontSize: 12,
  boxShadow: "var(--shadow-pop-raw)",
} as const;

const AXIS_TICK = { fontSize: 11, fill: "var(--muted-foreground)" } as const;
const GRID_STROKE = "var(--border)";
const LEGEND_STYLE = { fontSize: 12, color: "var(--muted-foreground)" } as const;

export interface ChartSeries {
  key: string;
  name: string;
  color: string;
}

/** Shared accessible-chart props. Labels fall back to a series-derived name so
 *  existing callers remain safe, but callers should pass a concise sentence. */
export interface ChartA11yProps {
  /** One-sentence chart name announced by screen readers. */
  label?: string;
  /** Optional longer explanation announced with the chart. */
  description?: string;
  /** Category axis header used in the hidden data table (e.g. "Month"). */
  xLabel?: string;
}

type ChartData = Record<string, any>[];

function formatCell(value: unknown): string {
  if (value === null || value === undefined || value === "") return "—";
  if (typeof value === "number") {
    if (!Number.isFinite(value)) return "—";
    return value.toLocaleString("en-IN");
  }
  if (typeof value === "string") return value;
  return String(value);
}

function defaultLabel(kind: string, series: ChartSeries[]): string {
  const names = series.map((s) => s.name).filter(Boolean);
  return names.length ? `${kind} chart: ${names.join(", ")}` : `${kind} chart`;
}

export interface ChartDataTableColumn {
  key: string;
  label: string;
  format?: (value: unknown, row: Record<string, unknown>) => string;
}

/** Visually-hidden table mirroring a chart's data for screen readers. */
export function ChartDataTable({
  caption,
  columns,
  data,
}: {
  caption: string;
  columns: ChartDataTableColumn[];
  data: ChartData;
}) {
  return (
    <div className="sr-only">
      <table>
        <caption>{caption}</caption>
        <thead>
          <tr>
            {columns.map((c) => (
              <th key={c.key} scope="col">
                {c.label}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {data.map((row, i) => (
            <tr key={i}>
              {columns.map((c) => (
                <td key={c.key}>{c.format ? c.format(row[c.key], row) : formatCell(row[c.key])}</td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function ChartFrame({
  label,
  description,
  table,
  children,
}: {
  label: string;
  description?: string;
  table: ReactNode;
  children: ReactNode;
}) {
  const announced = description ? `${label}. ${description}` : label;
  return (
    <div className="h-full w-full">
      <figure className="m-0 h-full w-full">
        <div role="img" aria-label={announced} className="h-full w-full">
          {children}
        </div>
      </figure>
      {table}
    </div>
  );
}

function cartesianTable({
  caption,
  xKey,
  xLabel,
  xTickFormatter,
  series,
  data,
  formatValue,
}: {
  caption: string;
  xKey: string;
  xLabel?: string;
  xTickFormatter?: (value: string) => string;
  series: ChartSeries[];
  data: ChartData;
  formatValue?: (value: unknown) => string;
}): ReactNode {
  return (
    <ChartDataTable
      caption={caption}
      columns={[
        {
          key: xKey,
          label: xLabel ?? xKey,
          format: (value) =>
            typeof value === "string" && xTickFormatter ? xTickFormatter(value) : formatCell(value),
        },
        ...series.map((s) => ({
          key: s.key,
          label: s.name,
          format: formatValue ? (value: unknown) => formatValue(value) : (value: unknown) => formatCell(value),
        })),
      ]}
      data={data}
    />
  );
}

/** Stacked monotone areas (tenant dashboard attendance trend). */
export function StackedAreaChart({
  data,
  xKey,
  xTickFormatter,
  tooltipLabelFormatter,
  series,
  marginLeft = -18,
  marginTop = 6,
  label,
  description,
  xLabel,
  valueFormatter,
}: {
  data: ChartData;
  xKey: string;
  xTickFormatter?: (value: string) => string;
  tooltipLabelFormatter?: (value: unknown) => string;
  series: ChartSeries[];
  marginLeft?: number;
  marginTop?: number;
  valueFormatter?: (value: unknown) => string;
} & ChartA11yProps) {
  const resolvedLabel = label ?? defaultLabel("Stacked area", series);
  return (
    <ChartFrame
      label={resolvedLabel}
      description={description}
      table={cartesianTable({
        caption: `${resolvedLabel} data`,
        xKey,
        xLabel,
        xTickFormatter,
        series,
        data,
        formatValue: valueFormatter,
      })}
    >
      <ResponsiveContainer width="100%" height="100%" minWidth={0} minHeight={0}>
        <AreaChart
          data={data}
          title={resolvedLabel}
          desc={description ?? resolvedLabel}
          margin={{ top: marginTop, right: 8, left: marginLeft, bottom: 0 }}
        >
          <CartesianGrid stroke={GRID_STROKE} vertical={false} />
          <XAxis
            dataKey={xKey}
            tickFormatter={xTickFormatter}
            tick={AXIS_TICK}
            tickLine={false}
            axisLine={false}
            interval="preserveStartEnd"
          />
          <YAxis tick={AXIS_TICK} tickLine={false} axisLine={false} allowDecimals={false} />
          <Tooltip contentStyle={TOOLTIP_STYLE} labelFormatter={tooltipLabelFormatter} />
          <Legend wrapperStyle={LEGEND_STYLE} iconType="circle" iconSize={8} />
          {series.map((s) => (
            <Area
              key={s.key}
              type="monotone"
              dataKey={s.key}
              name={s.name}
              stackId="a"
              stroke={s.color}
              fill={s.color}
              fillOpacity={0.16}
              isAnimationActive={false}
            />
          ))}
        </AreaChart>
      </ResponsiveContainer>
    </ChartFrame>
  );
}

/** Monotone areas with vertical gradient fills (headcount, platform growth). */
export function GradientAreaChart({
  data,
  xKey,
  xTickFormatter,
  tooltipLabelFormatter,
  series,
  gradientId,
  marginLeft = -14,
  marginTop = 8,
  yWidth,
  showLegend = false,
  label,
  description,
  xLabel,
  valueFormatter,
}: {
  data: ChartData;
  xKey: string;
  xTickFormatter?: (value: string) => string;
  tooltipLabelFormatter?: (value: unknown) => string;
  series: ChartSeries[];
  gradientId: string;
  marginLeft?: number;
  marginTop?: number;
  yWidth?: number;
  showLegend?: boolean;
  valueFormatter?: (value: unknown) => string;
} & ChartA11yProps) {
  const resolvedLabel = label ?? defaultLabel("Area", series);
  return (
    <ChartFrame
      label={resolvedLabel}
      description={description}
      table={cartesianTable({
        caption: `${resolvedLabel} data`,
        xKey,
        xLabel,
        xTickFormatter,
        series,
        data,
        formatValue: valueFormatter,
      })}
    >
      <ResponsiveContainer width="100%" height="100%" minWidth={0} minHeight={0}>
        <AreaChart
          data={data}
          title={resolvedLabel}
          desc={description ?? resolvedLabel}
          margin={{ top: marginTop, right: 8, left: marginLeft, bottom: 0 }}
        >
          <defs>
            {series.map((s) => (
              <linearGradient key={s.key} id={`${gradientId}-${s.key}`} x1="0" y1="0" x2="0" y2="1">
                <stop offset="0%" stopColor={s.color} stopOpacity={0.25} />
                <stop offset="100%" stopColor={s.color} stopOpacity={0.02} />
              </linearGradient>
            ))}
          </defs>
          <CartesianGrid stroke={GRID_STROKE} vertical={false} />
          <XAxis dataKey={xKey} tickFormatter={xTickFormatter} tick={AXIS_TICK} tickLine={false} axisLine={false} />
          <YAxis tick={AXIS_TICK} tickLine={false} axisLine={false} width={yWidth} allowDecimals={false} />
          <Tooltip contentStyle={TOOLTIP_STYLE} labelFormatter={tooltipLabelFormatter} />
          {showLegend && <Legend wrapperStyle={LEGEND_STYLE} iconType="circle" iconSize={8} />}
          {series.map((s) => (
            <Area
              key={s.key}
              type="monotone"
              dataKey={s.key}
              name={s.name}
              stroke={s.color}
              strokeWidth={2}
              fill={`url(#${gradientId}-${s.key})`}
              isAnimationActive={false}
            />
          ))}
        </AreaChart>
      </ResponsiveContainer>
    </ChartFrame>
  );
}

/** Simple bar chart (reports: joins/exits, leave days, exits per month). */
export function SimpleBarChart({
  data,
  xKey = "label",
  series,
  yWidth = 40,
  marginLeft = -18,
  label,
  description,
  xLabel,
  valueFormatter,
}: {
  data: ChartData;
  xKey?: string;
  series: ChartSeries[];
  yWidth?: number;
  marginLeft?: number;
  valueFormatter?: (value: unknown) => string;
} & ChartA11yProps) {
  const resolvedLabel = label ?? defaultLabel("Bar", series);
  return (
    <ChartFrame
      label={resolvedLabel}
      description={description}
      table={cartesianTable({
        caption: `${resolvedLabel} data`,
        xKey,
        xLabel,
        series,
        data,
        formatValue: valueFormatter,
      })}
    >
      <ResponsiveContainer width="100%" height="100%" minWidth={0} minHeight={0}>
        <BarChart
          data={data}
          title={resolvedLabel}
          desc={description ?? resolvedLabel}
          margin={{ top: 8, right: 8, left: marginLeft, bottom: 0 }}
        >
          <CartesianGrid stroke={GRID_STROKE} vertical={false} />
          <XAxis dataKey={xKey} tick={AXIS_TICK} tickLine={false} axisLine={false} />
          <YAxis tick={AXIS_TICK} tickLine={false} axisLine={false} width={yWidth} allowDecimals={false} />
          <Tooltip contentStyle={TOOLTIP_STYLE} />
          <Legend wrapperStyle={LEGEND_STYLE} iconType="circle" iconSize={8} />
          {series.map((s) => (
            <Bar key={s.key} dataKey={s.key} name={s.name} fill={s.color} radius={[3, 3, 0, 0]} isAnimationActive={false} />
          ))}
        </BarChart>
      </ResponsiveContainer>
    </ChartFrame>
  );
}

/** Simple line chart (reports: attendance rate, net payout trend). */
export function SimpleLineChart({
  data,
  xKey = "label",
  series,
  yWidth = 40,
  yDomain,
  yUnit,
  yTickFormatter,
  tooltipFormatter,
  marginLeft = -18,
  label,
  description,
  xLabel,
  valueFormatter,
}: {
  data: ChartData;
  xKey?: string;
  series: ChartSeries[];
  yWidth?: number;
  yDomain?: [number, number];
  yUnit?: string;
  yTickFormatter?: (value: number) => string;
  tooltipFormatter?: (value: number | string) => [string, string];
  marginLeft?: number;
  valueFormatter?: (value: unknown) => string;
} & ChartA11yProps) {
  const resolvedLabel = label ?? defaultLabel("Line", series);
  const formatValue = valueFormatter
    ? (value: unknown) => valueFormatter(value)
    : yUnit
      ? (value: unknown) => (typeof value === "number" ? `${formatCell(value)}${yUnit}` : formatCell(value))
      : undefined;
  return (
    <ChartFrame
      label={resolvedLabel}
      description={description}
      table={cartesianTable({
        caption: `${resolvedLabel} data`,
        xKey,
        xLabel,
        series,
        data,
        formatValue,
      })}
    >
      <ResponsiveContainer width="100%" height="100%" minWidth={0} minHeight={0}>
        <LineChart
          data={data}
          title={resolvedLabel}
          desc={description ?? resolvedLabel}
          margin={{ top: 8, right: 8, left: marginLeft, bottom: 0 }}
        >
          <CartesianGrid stroke={GRID_STROKE} vertical={false} />
          <XAxis dataKey={xKey} tick={AXIS_TICK} tickLine={false} axisLine={false} />
          <YAxis
            tick={AXIS_TICK}
            tickLine={false}
            axisLine={false}
            width={yWidth}
            domain={yDomain}
            unit={yUnit}
            tickFormatter={yTickFormatter}
          />
          <Tooltip contentStyle={TOOLTIP_STYLE} formatter={tooltipFormatter} />
          {series.map((s) => (
            <Line key={s.key} type="monotone" dataKey={s.key} name={s.name} stroke={s.color} strokeWidth={2} dot={false} isAnimationActive={false} />
          ))}
        </LineChart>
      </ResponsiveContainer>
    </ChartFrame>
  );
}

/** Pie with palette-cycled cells (dept distribution, plan mix). */
export function SeriesPieChart({
  data,
  dataKey,
  nameKey,
  innerRadius,
  outerRadius,
  tooltipFormatter,
  showLegend = false,
  label,
  description,
  xLabel,
  valueLabel,
}: {
  data: ChartData;
  dataKey: string;
  nameKey: string;
  innerRadius: string;
  outerRadius: string;
  tooltipFormatter?: (value: number | string, name: string) => [string, string];
  showLegend?: boolean;
  /** Column header for the slice label in the hidden table. */
  xLabel?: string;
  /** Column header for the slice value in the hidden table. */
  valueLabel?: string;
} & Omit<ChartA11yProps, "xLabel">) {
  const resolvedLabel = label ?? defaultLabel("Pie", [{ key: dataKey, name: valueLabel ?? dataKey, color: "" }]);
  return (
    <ChartFrame
      label={resolvedLabel}
      description={description}
      table={
        <ChartDataTable
          caption={`${resolvedLabel} data`}
          columns={[
            { key: nameKey, label: xLabel ?? "Category" },
            { key: dataKey, label: valueLabel ?? dataKey },
          ]}
          data={data}
        />
      }
    >
      <ResponsiveContainer width="100%" height="100%" minWidth={0} minHeight={0}>
        <PieChart title={resolvedLabel} desc={description ?? resolvedLabel}>
          <Pie data={data} dataKey={dataKey} nameKey={nameKey} innerRadius={innerRadius} outerRadius={outerRadius} paddingAngle={2} strokeWidth={0} isAnimationActive={false}>
            {data.map((entry, i) => (
              <Cell key={String(entry[nameKey] ?? i)}
                fill={CHART.series[i % CHART.series.length]}
                aria-label={`${String(entry[nameKey] ?? "Segment")}: ${entry[dataKey]}`} />
            ))}
          </Pie>
          <Tooltip contentStyle={TOOLTIP_STYLE} formatter={tooltipFormatter} />
          {showLegend && <Legend wrapperStyle={LEGEND_STYLE} iconType="circle" iconSize={8} />}
        </PieChart>
      </ResponsiveContainer>
    </ChartFrame>
  );
}

export interface DonutSlice {
  name: string;
  value: number;
  color?: string;
}

/** Small donut (attendance overview, leave summary). Slice color wins;
 *  otherwise the palette cycles. Callers color the "no data" placeholder
 *  slice with CHART.muted explicitly. */
export function DonutChart({
  data,
  label,
  description,
  legend = false,
  valueLabel = "Value",
}: {
  data: DonutSlice[];
  label?: string;
  description?: string;
  /** Render a visible name + value legend beside the donut (for callers
   *  that do not provide their own legend list). */
  legend?: boolean;
  valueLabel?: string;
} & Omit<ChartA11yProps, "xLabel">) {
  const total = data.reduce((sum, s) => sum + (Number.isFinite(s.value) ? s.value : 0), 0);
  const slices = data.map((s) => `${s.name} ${formatCell(s.value)}`).join(", ");
  const resolvedLabel =
    label ?? `Donut chart: ${slices || "no data"}; total ${formatCell(total)}.`;
  const table = (
    <ChartDataTable
      caption={`${resolvedLabel} data`}
      columns={[
        { key: "name", label: "Category" },
        { key: "value", label: valueLabel },
      ]}
      data={data}
    />
  );
  const chart = (
    <ChartFrame label={resolvedLabel} description={description} table={legend ? undefined : table}>
      <ResponsiveContainer width="100%" height="100%" minWidth={0} minHeight={0}>
        <PieChart title={resolvedLabel} desc={description ?? resolvedLabel}>
          <Pie data={data} dataKey="value" innerRadius="68%" outerRadius="95%" paddingAngle={2} strokeWidth={0} isAnimationActive={false}>
            {data.map((s, i) => (
              <Cell
                key={s.name}
                fill={s.color ?? CHART.series[i % CHART.series.length]}
              />
            ))}
          </Pie>
        </PieChart>
      </ResponsiveContainer>
    </ChartFrame>
  );
  if (!legend) return chart;
  return (
    <div className="flex h-full w-full items-center gap-3">
      <div className="h-full min-h-0 min-w-0 flex-1">{chart}</div>
      <ul className="min-w-0 flex-1 space-y-1.5 text-xs">
        {data.map((s, i) => (
          <li key={s.name} className="flex items-center justify-between gap-2">
            <span className="flex min-w-0 items-center gap-1.5 text-muted-foreground">
              <span
                aria-hidden="true"
                className="h-2 w-2 shrink-0 rounded-full"
                style={{ backgroundColor: s.color ?? CHART.series[i % CHART.series.length] }}
              />
              <span className="truncate">{s.name}</span>
            </span>
            <span className="font-medium tabular-nums">{formatCell(s.value)}</span>
          </li>
        ))}
      </ul>
      {table}
    </div>
  );
}
