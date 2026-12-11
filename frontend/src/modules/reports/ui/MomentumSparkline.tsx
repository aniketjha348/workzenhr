"use client";

// Tiny inline sparkline for the KPI strip — dependency-free SVG so the
// headline numbers don't wait on the lazy Recharts chunk.
// `values` is the last-N-days series; the line is drawn as a gentle curve.
// The path builder now lives in the shared Sparkline (A3); this module keeps
// its existing role="img" + aria-label contract for DashboardKpis.

import { buildSparklinePath } from "@/components/shared/Sparkline";

export function MomentumSparkline({
  values,
  color = "currentColor",
  width = 96,
  height = 30,
  label,
}: {
  values: number[];
  color?: string;
  width?: number;
  height?: number;
  label?: string;
}) {
  if (values.length < 2) return null;
  const { line, area } = buildSparklinePath(values, width, height);
  const gid = `spark-${values.length}-${Math.round(values.reduce((a, b) => a + b, 0))}`;
  return (
    <svg
      className="w-full overflow-visible"
      viewBox={`0 0 ${width} ${height}`}
      role="img"
      aria-label={label ?? "Recent trend"}
      style={{ height, width: "100%" }}
    >
      <defs>
        <linearGradient id={gid} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor={color} stopOpacity="0.22" />
          <stop offset="100%" stopColor={color} stopOpacity="0" />
        </linearGradient>
      </defs>
      <path d={area} fill={`url(#${gid})`} />
      <path d={line} fill="none" stroke={color} strokeWidth="1.5" strokeLinecap="round" />
    </svg>
  );
}
