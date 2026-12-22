"use client";

import { Skeleton } from "@/components/ui/skeleton";

// Extracted from tenant-app.tsx in Wave 20 (plan sections 5.11/6/13.1).
/** Route-shaped placeholders: each matches the page family it stands in for. */
export type PageLoadingVariant = "dashboard" | "table" | "detail" | "form";

function DashboardSkeleton() {
  return (
    <div className="space-y-4">
      <div className="space-y-2">
        <Skeleton className="h-8 w-52" />
        <Skeleton className="h-4 w-80 max-w-full" />
      </div>
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {[0, 1, 2, 3].map((i) => (
          <div key={i} className="rounded-lg border border-border bg-card p-5 shadow-xs">
            <div className="mb-4 flex items-center justify-between gap-3">
              <Skeleton className="h-4 w-24" />
              <Skeleton className="h-10 w-10 rounded-full" />
            </div>
            <Skeleton className="mb-2 h-7 w-20" />
            <Skeleton className="h-3.5 w-28" />
          </div>
        ))}
      </div>
      <div className="grid gap-4 lg:grid-cols-3">
        <Skeleton className="h-64 rounded-lg lg:col-span-2" />
        <Skeleton className="h-64 rounded-lg" />
      </div>
    </div>
  );
}

function TableSkeleton() {
  return (
    <div className="space-y-4">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="space-y-2">
          <Skeleton className="h-8 w-48" />
          <Skeleton className="h-4 w-72 max-w-full" />
        </div>
        <Skeleton className="h-10 w-36 rounded-lg" />
      </div>
      <div className="flex flex-wrap items-center gap-3 rounded-lg border border-border bg-card p-4 shadow-xs">
        <Skeleton className="h-10 w-full flex-1 sm:min-w-64" />
        <Skeleton className="h-10 w-36" />
        <Skeleton className="h-10 w-36" />
      </div>
      <div className="overflow-hidden rounded-lg border border-border bg-card shadow-xs">
        <div className="grid grid-cols-5 gap-4 border-b border-border bg-muted/40 px-4 py-3">
          {[0, 1, 2, 3, 4].map((c) => (
            <Skeleton key={c} className="h-4 w-20" />
          ))}
        </div>
        <div className="divide-y divide-border/50">
          {[0, 1, 2, 3, 4, 5, 6, 7].map((r) => (
            <div key={r} className="grid grid-cols-5 gap-4 px-4 py-3.5">
              {[0, 1, 2, 3, 4].map((c) => (
                <Skeleton
                  key={c}
                  className="h-4"
                  style={{ width: `${65 + ((r * 13 + c * 17) % 30)}%` }}
                />
              ))}
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

function DetailSkeleton() {
  return (
    <div className="space-y-4">
      <Skeleton className="h-4 w-24" />
      <div className="flex items-center gap-4">
        <Skeleton className="h-14 w-14 rounded-full" />
        <div className="space-y-2">
          <Skeleton className="h-7 w-48" />
          <Skeleton className="h-4 w-64 max-w-full" />
        </div>
      </div>
      <div className="flex gap-2 border-b border-border pb-2">
        {[0, 1, 2, 3].map((i) => (
          <Skeleton key={i} className="h-9 w-24" />
        ))}
      </div>
      <div className="grid gap-4 rounded-lg border border-border bg-card p-5 shadow-xs sm:grid-cols-2">
        {[0, 1, 2, 3, 4, 5].map((i) => (
          <div key={i} className="space-y-2">
            <Skeleton className="h-3.5 w-24" />
            <Skeleton className="h-5 w-40" />
          </div>
        ))}
      </div>
    </div>
  );
}

function FormSkeleton() {
  return (
    <div className="space-y-4">
      <div className="space-y-2">
        <Skeleton className="h-8 w-48" />
        <Skeleton className="h-4 w-80 max-w-full" />
      </div>
      <div className="space-y-4 rounded-lg border border-border bg-card p-5 shadow-xs">
        <Skeleton className="h-5 w-40" />
        <div className="grid gap-4 sm:grid-cols-2">
          {[0, 1, 2, 3, 4, 5].map((i) => (
            <div key={i} className="space-y-2">
              <Skeleton className="h-3.5 w-24" />
              <Skeleton className="h-10 w-full" />
            </div>
          ))}
        </div>
        <div className="flex justify-end gap-2 border-t border-border/60 pt-4">
          <Skeleton className="h-10 w-24" />
          <Skeleton className="h-10 w-28" />
        </div>
      </div>
    </div>
  );
}

/** Layout-shaped placeholder while a lazy page chunk loads. */
export function PageLoading({ variant = "dashboard" }: { variant?: PageLoadingVariant }) {
  return (
    <div role="status" aria-label="Loading page" aria-busy="true" data-variant={variant}>
      <div aria-hidden="true" className="space-y-4">
        {variant === "table" ? (
          <TableSkeleton />
        ) : variant === "detail" ? (
          <DetailSkeleton />
        ) : variant === "form" ? (
          <FormSkeleton />
        ) : (
          <DashboardSkeleton />
        )}
      </div>
    </div>
  );
}
