"use client";

// Extracted from tenant-app.tsx in Wave 20 (plan sections 5.11/6/13.1).
/** Layout-shaped placeholder while a lazy page chunk loads. */
export function PageLoading() {
  return (
    <div className="space-y-4" role="status" aria-label="Loading page">
      <div className="h-8 w-56 animate-pulse rounded-md bg-muted" />
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {[0, 1, 2, 3].map((i) => (
          <div key={i} className="h-24 animate-pulse rounded-lg bg-muted" />
        ))}
      </div>
      <div className="h-64 animate-pulse rounded-lg bg-muted" />
    </div>
  );
}
