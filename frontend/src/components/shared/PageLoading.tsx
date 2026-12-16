"use client";

import { Skeleton } from "@/components/ui/skeleton";

// Extracted from tenant-app.tsx in Wave 20 (plan sections 5.11/6/13.1).
/** Layout-shaped placeholder while a lazy page chunk loads. */
export function PageLoading() {
  return (
    <div role="status" aria-label="Loading page" aria-busy="true">
      <div aria-hidden="true" className="space-y-4">
        <Skeleton className="h-8 w-56" />
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {[0, 1, 2, 3].map((i) => (
            <Skeleton key={i} className="h-24 rounded-lg" />
          ))}
        </div>
        <Skeleton className="h-64 rounded-lg" />
      </div>
    </div>
  );
}
