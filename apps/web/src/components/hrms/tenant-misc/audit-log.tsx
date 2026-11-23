"use client"
import { useApi } from "@/lib/client/api"
import { fmtDateTime } from "@/lib/client/format"
import { PageHeader, DataTable, type Column } from "@/components/hrms/primitives"

// ---------------- Tenant audit logs ----------------
interface TAuditRow { id: string; actorEmail: string; actorRole: string | null; action: string; entityType: string | null; entityId: string | null; meta: Record<string, unknown> | null; createdAt: string }

export function AuditLogPage() {
  const { data, loading, error, refresh } = useApi<{ total: number; logs: TAuditRow[] }>("/api/v1/tenant/audit-logs?pageSize=50")
  const columns: Column<TAuditRow>[] = [
    { key: "when", header: "When", sortValue: (r) => r.createdAt, render: (r) => <span className="whitespace-nowrap text-xs text-stone-500">{fmtDateTime(r.createdAt)}</span> },
    { key: "actor", header: "Actor", render: (r) => <div><p className="text-sm font-medium">{r.actorEmail}</p><p className="text-xs text-stone-400">{r.actorRole}</p></div> },
    { key: "action", header: "Action", render: (r) => <span className="rounded bg-stone-100 px-1.5 py-0.5 font-mono text-xs text-stone-700">{r.action}</span> },
    { key: "entity", header: "Entity", hideOnMobile: true, render: (r) => <span className="text-xs text-stone-500">{r.entityType || "—"}</span> },
    { key: "meta", header: "Detail", hideOnMobile: true, render: (r) => r.meta ? <span className="text-xs text-stone-400">{JSON.stringify(r.meta).slice(0, 44)}…</span> : null },
  ]
  return (
    <div className="space-y-5">
      <PageHeader title="Audit logs" description="Workspace activity — who did what, when." breadcrumbs={["Admin", "Audit logs"]} />
      <DataTable columns={columns} rows={data?.logs || []} loading={loading} error={error} onRetry={refresh}
        searchKeys={(r) => `${r.actorEmail} ${r.action}`} pageSize={15} emptyTitle="No audit events" />
    </div>
  )
}
