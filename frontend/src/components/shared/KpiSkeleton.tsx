"use client";

import { Skeleton } from "@/components/ui/skeleton";
import { cn } from "@/shared/utils/cn";

// ---------- KpiSkeleton ----------
// Mirrors either StatCard's grid shell ("cards") or DashboardKpis's connected
// strip ("strip") so loading and loaded states keep identical footprint and columns.

export function KpiSkeleton({
  count = 4,
  variant = "cards",
  className,
}: {
  count?: number;
  variant?: "cards" | "strip";
  className?: string;
}) {
  const safeCount = Number.isFinite(count) ? Math.max(0, Math.floor(count)) : 0;
  if (variant === "strip") {
    return (
      <div
        role="status"
        aria-label="Loading metrics"
        aria-busy="true"
        className={cn("grid grid-cols-2 gap-3 md:grid-cols-3 md:gap-4 2xl:grid-cols-6", className)}
      >
        {Array.from({ length: safeCount }).map((_, i) => (
          <div key={i} className="flex min-h-[104px] flex-col rounded-lg border border-border bg-card p-3 shadow-xs sm:p-4">
            <div className="flex items-start justify-between gap-2 sm:items-center">
              <div className="min-w-0 flex-1 space-y-1.5">
                <Skeleton className="h-3.5 w-20" />
                <Skeleton className="h-7 w-14" />
              </div>
              <Skeleton className="h-8 w-8 shrink-0 rounded-lg sm:h-9 sm:w-9" />
            </div>
            <Skeleton className="mt-1.5 h-3 w-24" />
            <div className="mt-auto flex min-h-6 items-center pt-1.5">
              <Skeleton className="h-2.5 w-24" />
            </div>
          </div>
        ))}
      </div>
    );
  }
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
            <Skeleton className="h-3.5 w-24" />
            <Skeleton className="h-7 w-7 rounded-md" />
          </div>
          <Skeleton className="mt-3 h-8 w-24" />
          <Skeleton className="mt-2 h-3 w-16" />
        </div>
      ))}
    </div>
  );
}
