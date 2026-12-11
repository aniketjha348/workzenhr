"use client";

// Tiny inline sparkline for the KPI strip — dependency-free SVG so the
// headline numbers don't wait on the lazy Recharts chunk.
// `values` is the last-N-days series; the line is drawn as a gentle curve.

function buildPath(values: number[], width: number, height: number, pad = 3): { line: string; area: string } {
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
  const { line, area } = buildPath(values, width, height);
  const gid = `spark-${values.length}-${Math.round(values.reduce((a, b) => a + b, 0))}`;
  return (
    <svg
      width={width}
      height={height}
      viewBox={`0 0 ${width} ${height}`}
      className="overflow-visible"
      role="img"
      aria-label={label ?? "Recent trend"}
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
