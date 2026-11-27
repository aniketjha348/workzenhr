export function DashboardSkeleton() {
  return (
    <div className="space-y-5 sm:space-y-6" role="status" aria-label="Loading dashboard">
      <div className="h-14 animate-pulse rounded-lg bg-muted" />
      <div className="space-y-3">
        <div className="h-3 w-28 animate-pulse rounded bg-muted" />
        <div className="grid gap-3 sm:grid-cols-2 sm:gap-4 lg:grid-cols-4">
          {[1, 2, 3, 4].map((i) => <div key={i} className="h-24 animate-pulse rounded-lg bg-muted" />)}
        </div>
      </div>
      <div className="space-y-3">
        <div className="h-3 w-36 animate-pulse rounded bg-muted" />
        <div className="grid gap-3 sm:gap-4 lg:grid-cols-3">
          <div className="h-56 animate-pulse rounded-lg bg-muted lg:col-span-2" />
          <div className="h-56 animate-pulse rounded-lg bg-muted" />
        </div>
      </div>
      <div className="space-y-3">
        <div className="h-3 w-32 animate-pulse rounded bg-muted" />
        <div className="grid gap-3 sm:gap-4 lg:grid-cols-3">
          <div className="h-64 animate-pulse rounded-lg bg-muted lg:col-span-2" />
          <div className="h-64 animate-pulse rounded-lg bg-muted" />
        </div>
        <div className="grid gap-3 sm:gap-4 lg:grid-cols-3">
          {[1, 2, 3].map((i) => <div key={i} className="h-32 animate-pulse rounded-lg bg-muted" />)}
        </div>
      </div>
    </div>
  )
}
