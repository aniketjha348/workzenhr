"use client";

// Overtime badge used in attendance tables — moved verbatim from the old
// `components/tenant/timemoney/bits.tsx` (plan §6 split: attendance
// presentational primitives land with the attendance module).

/** Overtime badge used in attendance tables. */
export function OtBadge({ minutes }: { minutes: number }) {
  if (!minutes || minutes <= 0) return <span className="text-muted-foreground">—</span>;
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  return (
    <span className="inline-flex items-center rounded-md border border-warning/30 bg-warning-subtle px-1.5 py-0.5 text-xs font-medium text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning">
      +{h > 0 ? `${h}h ` : ""}
      {m > 0 ? `${m}m` : h > 0 ? "" : `${m}m`}
    </span>
  );
}
