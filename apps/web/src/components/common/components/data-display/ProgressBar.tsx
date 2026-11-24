import React from "react";
import { cn } from "../../utils/cn";

export function ProgressBar({
  value,
  max = 100,
  label,
  tone = "emerald",
  className,
}: {
  value: number;
  max?: number;
  label?: string;
  tone?: "emerald" | "amber" | "rose";
  className?: string;
}) {
  const pct = max > 0 ? Math.min(100, Math.max(0, (value / max) * 100)) : 0;
  const color = tone === "amber" ? "bg-amber-600" : tone === "rose" ? "bg-rose-600" : "bg-emerald-600";
  return (
    <div
      className={cn("h-1.5 w-full rounded-full bg-stone-100", className)}
      role="progressbar"
      aria-label={label}
      aria-valuemin={0}
      aria-valuemax={max}
      aria-valuenow={value}
    >
      <div className={cn("h-1.5 rounded-full", color)} style={{ width: `${pct}%` }} />
    </div>
  );
}
