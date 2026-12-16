"use client";

import { useId } from "react";
import { cn } from "@/shared/utils/cn";

// ---------- Sparkline ----------
// Shared pure sparkline (A3). Dependency-free SVG, following the existing
// MomentumSparkline precedent: KPI numbers must not wait on the lazy
// Recharts chunk. `aria-hidden`: this is a visual only — the parent owns
// the accessible summary (e.g. KPICard renders role="img" + aria-label).

export function buildSparklinePath(
  values: number[],
  width: number,
  height: number,
  pad = 3,
): { line: string; area: string } {
  if (values.length === 0) return { line: "", area: "" };
  const max = Math.max(...values);
  const min = Math.min(...values);
  const span = max - min || 1;
  const stepX = (width - pad * 2) / Math.max(values.length - 1, 1);
  const points = values.map((v, i) => {
    const x = pad + i * stepX;
    const y = pad + (height - pad * 2) * (1 - (v - min) / span);
    return [x, y] as const;
  });

  // Catmull-Rom-ish smoothing via quadratic midpoints — cheap and smooth.
  let line = `M ${points[0][0].toFixed(1)} ${points[0][1].toFixed(1)}`;
  for (let i = 1; i < points.length; i++) {
    const [px, py] = points[i - 1];
    const [cx, cy] = points[i];
    const mx = (px + cx) / 2;
    line += ` Q ${px.toFixed(1)} ${py.toFixed(1)} ${mx.toFixed(1)} ${((py + cy) / 2).toFixed(1)}`;
    if (i === points.length - 1) line += ` T ${cx.toFixed(1)} ${cy.toFixed(1)}`;
  }
  const last = points[points.length - 1];
  const area = `${line} L ${last[0].toFixed(1)} ${height} L ${points[0][0].toFixed(1)} ${height} Z`;
  return { line, area };
}

export interface SparklineProps {
  values: number[];
  /** Stroke/fill colour; defaults to currentColor so parents tint via text colour. */
  color?: string;
  width?: number;
  height?: number;
  className?: string;
}

export function Sparkline({ values, color = "var(--primary)", width = 96, height = 30, className }: SparklineProps) {
  const reactId = useId().replace(/:/g, "");
  if (values.length < 2) return null;
  const { line, area } = buildSparklinePath(values, width, height);
  const gid = `spark-${reactId}`;
  return (
    <svg
      width={width}
      height={height}
      viewBox={`0 0 ${width} ${height}`}
      className={cn("overflow-visible", className)}
      aria-hidden="true"
      focusable="false"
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
