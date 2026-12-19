"use client";

// Sticky bulk-action bar shared by every multi-select surface (#47).
// Consumers own the selection set and the mutations; this provides only the
// accessible container, the live count and the clear-selection affordance.

import type { ReactNode } from "react";
import { X } from "lucide-react";
import { Button } from "@/components/ui/button";

export function BulkActionBar({
  count,
  onClear,
  children,
  label = "selected",
}: {
  count: number;
  onClear: () => void;
  children?: ReactNode;
  label?: string;
}) {
  if (count === 0) return null;
  return (
    <div
      role="region"
      aria-label="Bulk actions"
      className="sticky bottom-[calc(4.5rem+env(safe-area-inset-bottom))] z-10 flex flex-wrap items-center gap-2 rounded-lg border bg-card p-3 shadow-lg lg:bottom-4"
    >
      <span className="text-sm font-medium tabular-nums" aria-live="polite">
        {count} {label}
      </span>
      {children}
      <Button type="button" variant="ghost" size="sm" className="ml-auto" onClick={onClear}>
        <X className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Clear
      </Button>
    </div>
  );
}

// ---------- Partial-failure reporting ----------

export interface BulkFailure {
  /** Human label of the row (employee name, request title, ...). */
  name: string;
  message: string;
}

export interface BulkOutcome {
  total: number;
  /** Fully completed (finalised) rows. */
  done: number;
  /** Rows accepted but moved to the next approval level. */
  moved: number;
  failed: BulkFailure[];
}

/**
 * Runs `attempt` for every item and collects per-row outcomes - one failure
 * never blocks the rest. `verb` (past tense) shapes the toast message.
 */
export async function runBulk<T>(
  items: readonly T[],
  attempt: (item: T) => Promise<{ pendingApproval?: boolean | null } | void>,
  nameOf: (item: T) => string,
): Promise<BulkOutcome> {
  const settled = await Promise.allSettled(items.map((item) => attempt(item)));
  const outcome: BulkOutcome = { total: items.length, done: 0, moved: 0, failed: [] };
  settled.forEach((result, index) => {
    if (result.status === "fulfilled") {
      if ((result.value as { pendingApproval?: boolean | null } | void)?.pendingApproval) outcome.moved += 1;
      else outcome.done += 1;
    } else {
      const reason = result.reason;
      outcome.failed.push({
        name: nameOf(items[index]),
        message: reason instanceof Error ? reason.message : "Unknown error",
      });
    }
  });
  return outcome;
}

/**
 * One-line summary for a toast: "3 approved, 1 moved to the next approval
 * level, 2 failed: Aarav (leave balance exhausted); Meera (…)".
 * The first three failures are named; the rest are counted.
 */
export function bulkOutcomeMessage(verbPast: string, outcome: BulkOutcome): string {
  const parts = [`${outcome.done} ${verbPast}`];
  if (outcome.moved) parts.push(`${outcome.moved} moved to the next approval level`);
  if (outcome.failed.length) {
    const named = outcome.failed
      .slice(0, 3)
      .map((failure) => `${failure.name} (${failure.message})`)
      .join("; ");
    const rest = outcome.failed.length > 3 ? `; +${outcome.failed.length - 3} more` : "";
    parts.push(`${outcome.failed.length} failed: ${named}${rest}`);
  }
  return `${parts.join(", ")}.`;
}
