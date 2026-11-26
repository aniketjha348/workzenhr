"use client"
import { useApi, mutate } from "@/lib/client/api"
import { fmtDateTime } from "@/lib/client/format"
import { Button } from "@/components/ui/button"
import { PageHeader, LoadingRows, EmptyState, ErrorState } from "@/components/hrms/primitives"
import { Bell } from "lucide-react"

// ---------------- Notifications page ----------------
export function NotificationsPage() {
  const { data, loading, error, refresh } = useApi<{ notifications: Array<{ id: string; title: string; body: string | null; kind: string; readAt: string | null; createdAt: string }>; unread: number }>("/api/v1/tenant/notifications")
  const markAll = async () => {
    await mutate("/api/v1/tenant/notifications", "PATCH", { all: true })
    refresh()
  }
  return (
    <div className="mx-auto max-w-2xl space-y-5">
      <PageHeader title="Notifications" description="Approvals, alerts and system events for your account." breadcrumbs={["Notifications"]}
        actions={data && data.unread > 0 && <Button variant="outline" size="sm" className="border-stone-200" onClick={markAll}>Mark all read</Button>} />
      {loading ? <LoadingRows rows={6} /> : error ? <ErrorState message={error} onRetry={refresh} /> : (
        <ul className="divide-y divide-stone-100 rounded-lg border border-stone-200 bg-white">
          {data?.notifications.map((n) => (
            <li key={n.id} className={`flex items-start gap-3 px-5 py-3.5 ${!n.readAt ? "bg-emerald-50/40" : ""}`}>
              <span className={`mt-1.5 h-2 w-2 shrink-0 rounded-full ${n.kind === "WARNING" ? "bg-amber-500" : n.kind === "ERROR" ? "bg-rose-500" : n.kind === "SUCCESS" ? "bg-emerald-500" : "bg-stone-300"}`} />
              <div className="min-w-0 flex-1">
                <p className="text-sm font-medium">{n.title}</p>
                {n.body && <p className="mt-0.5 text-sm text-stone-500">{n.body}</p>}
                <p className="mt-1 text-[11px] text-stone-400">{fmtDateTime(n.createdAt)}</p>
              </div>
            </li>
          ))}
          {data?.notifications.length === 0 && <li className="px-5 py-10"><EmptyState title="No notifications" icon={<Bell className="h-5 w-5" />} /></li>}
        </ul>
      )}
    </div>
  )
}
