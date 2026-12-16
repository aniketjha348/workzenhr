"use client";

// Pending-punch correction chip — moved verbatim from the old
// `components/tenant/timemoney/bits.tsx` (plan §6 split: attendance
// presentational primitives land with the attendance module).

/** Amber outline chip marking a pending punch correction on a record row. */
export function CorrectionChip() {
  return (
    <span className="inline-flex items-center gap-1 rounded-md border border-warning/30 bg-warning-subtle px-1.5 py-0.5 text-xs font-medium text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning">
      Correction pending
    </span>
  );
}
