"use client";

// Compact stat card used for live day/month summaries — moved verbatim from
// the old `components/tenant/timemoney/bits.tsx` (plan §6 split: attendance
// presentational primitives land with the attendance module).
import { ColorDot } from "@/components/shared/ColorDot";

export function StatChip({
  label,
  value,
  dot,
  hint,
}: {
  label: string;
  value: string | number;
  dot?: string;
  hint?: string;
}) {
  return (
    <div className="rounded-lg border bg-card p-4 shadow-xs">
      <div className="flex items-center gap-1.5">
        {dot && <ColorDot color={dot} />}
        <p className="truncate text-xs font-medium uppercase tracking-wide text-muted-foreground">{label}</p>
      </div>
      <p className="mt-1.5 text-xl font-semibold tabular-nums">{value}</p>
      {hint && <p className="mt-0.5 truncate text-xs text-muted-foreground">{hint}</p>}
    </div>
  );
}
