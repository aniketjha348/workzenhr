"use client";

import { Skeleton } from "@/components/ui/skeleton";
import { cn } from "@/shared/utils/cn";

// ---------- KpiSkeleton ----------
// Mirrors StatCard's shell (rounded-lg / border / p-5) so the load state and
// the loaded state share the same footprint — no layout jump on hydration.

export function KpiSkeleton({ count = 4, className }: { count?: number; className?: string }) {
  const safeCount = Number.isFinite(count) ? Math.max(0, Math.floor(count)) : 0;
  return (
    <div
      role="status"
      aria-label="Loading metrics"
      aria-busy="true"
      className={cn("grid gap-4 sm:grid-cols-2 xl:grid-cols-4", className)}
    >
      {Array.from({ length: safeCount }).map((_, i) => (
        <div key={i} className="rounded-lg border bg-card p-5 shadow-card">
          <div className="flex items-start justify-between gap-3">
            <Skeleton className="h-3 w-20" />
            <Skeleton className="h-7 w-7 rounded-md" />
          </div>
          <Skeleton className="mt-3 h-9 w-24" />
          <Skeleton className="mt-2 h-3 w-16" />
        </div>
      ))}
    </div>
  );
}
