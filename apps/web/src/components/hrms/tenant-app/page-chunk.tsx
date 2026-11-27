"use client"
import { Skeleton } from "@/components/ui/skeleton"

// Skeleton shown while a lazily-loaded page chunk streams in.
export function PageChunk() {
  return (
    <div className="space-y-4" role="status" aria-label="Loading page">
      <Skeleton className="h-7 w-56" />
      <div className="grid grid-cols-2 gap-4 md:grid-cols-4">
        {[0, 1, 2, 3].map((i) => <Skeleton key={i} className="h-24" />)}
      </div>
      <Skeleton className="h-72 w-full" />
    </div>
  )
}
