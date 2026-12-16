"use client";

// Shared Recharts composites, extracted so dashboard/report pages can
// React.lazy() them: recharts (~170KB compressed incl. d3/lodash) then
// loads only when a chart actually renders, not with the page shell.
// Pages pass plain data + series config; axes/tooltip styling lives here
// (identical values to the previous per-page inline charts).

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

type ChartData = Record<string, any>[];

/** Stacked monotone areas (tenant dashboard attendance trend). */
export function StackedAreaChart({
  data,
  xKey,
  xTickFormatter,
  tooltipLabelFormatter,
  series,
  marginLeft = -18,
  marginTop = 6,
}: {
  data: ChartData;
  xKey: string;
  xTickFormatter?: (value: string) => string;
  tooltipLabelFormatter?: (value: unknown) => string;
  series: ChartSeries[];
  marginLeft?: number;
  marginTop?: number;
}) {
  return (
    <ResponsiveContainer width="100%" height="100%" minWidth={0} minHeight={0}>
      <AreaChart data={data} margin={{ top: marginTop, right: 8, left: marginLeft, bottom: 0 }}>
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
}) {
  return (
    <ResponsiveContainer width="100%" height="100%" minWidth={0} minHeight={0}>
      <AreaChart data={data} margin={{ top: marginTop, right: 8, left: marginLeft, bottom: 0 }}>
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
  );
}

/** Simple bar chart (reports: joins/exits, leave days, exits per month). */
export function SimpleBarChart({
  data,
  xKey = "label",
  series,
  yWidth = 40,
  marginLeft = -18,
}: {
  data: ChartData;
  xKey?: string;
  series: ChartSeries[];
  yWidth?: number;
  marginLeft?: number;
}) {
  return (
    <ResponsiveContainer width="100%" height="100%" minWidth={0} minHeight={0}>
      <BarChart data={data} margin={{ top: 8, right: 8, left: marginLeft, bottom: 0 }}>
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
}) {
  return (
    <ResponsiveContainer width="100%" height="100%" minWidth={0} minHeight={0}>
      <LineChart data={data} margin={{ top: 8, right: 8, left: marginLeft, bottom: 0 }}>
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
}: {
  data: ChartData;
  dataKey: string;
  nameKey: string;
  innerRadius: string;
  outerRadius: string;
  tooltipFormatter?: (value: number | string, name: string) => [string, string];
  showLegend?: boolean;
}) {
  return (
    <ResponsiveContainer width="100%" height="100%" minWidth={0} minHeight={0}>
      <PieChart>
        <Pie data={data} dataKey={dataKey} nameKey={nameKey} innerRadius={innerRadius} outerRadius={outerRadius} paddingAngle={2} strokeWidth={0} isAnimationActive={false}>
          {data.map((entry, i) => (
            <Cell key={String(entry[nameKey] ?? i)} fill={CHART.series[i % CHART.series.length]} />
          ))}
        </Pie>
        <Tooltip contentStyle={TOOLTIP_STYLE} formatter={tooltipFormatter} />
        {showLegend && <Legend wrapperStyle={LEGEND_STYLE} iconType="circle" iconSize={8} />}
      </PieChart>
    </ResponsiveContainer>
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
export function DonutChart({ data }: { data: DonutSlice[] }) {
  return (
    <ResponsiveContainer width="100%" height="100%" minWidth={0} minHeight={0}>
      <PieChart>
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
  );
}
