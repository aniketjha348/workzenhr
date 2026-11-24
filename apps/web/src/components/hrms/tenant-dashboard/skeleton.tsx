export function DashboardSkeleton() {
  return (
    <div className="space-y-6" role="status" aria-label="Loading dashboard">
      <div className="h-16 animate-pulse rounded-lg bg-stone-100" />
      <div className="space-y-3">
        <div className="h-3 w-28 animate-pulse rounded bg-stone-100" />
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {[1, 2, 3, 4].map((i) => <div key={i} className="h-24 animate-pulse rounded-lg bg-stone-100" />)}
        </div>
      </div>
      <div className="space-y-3">
        <div className="h-3 w-36 animate-pulse rounded bg-stone-100" />
        <div className="grid gap-4 lg:grid-cols-3">
          <div className="h-56 animate-pulse rounded-lg bg-stone-100 lg:col-span-2" />
          <div className="h-56 animate-pulse rounded-lg bg-stone-100" />
        </div>
      </div>
    </div>
  )
}
