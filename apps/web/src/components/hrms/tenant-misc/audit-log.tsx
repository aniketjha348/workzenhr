"use client"
import { useState } from "react"
import { useApi } from "@/lib/client/api"
import { fmtDateTime } from "@/lib/client/format"
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { PageHeader, DataTable, type Column } from "@/components/hrms/primitives"

// ---------------- Tenant audit logs ----------------
interface TAuditRow { id: string; actorEmail: string; actorRole: string | null; action: string; entityType: string | null; entityId: string | null; meta: Record<string, unknown> | null; createdAt: string }

export function AuditLogPage() {
  const [page, setPage] = useState(1)
  const [search, setSearch] = useState("")
  const [selected, setSelected] = useState<TAuditRow | null>(null)
  const pageSize = 25
  const params = new URLSearchParams({ page: String(page), pageSize: String(pageSize) })
  if (search.trim()) params.set("q", search.trim())
  const { data, loading, error, refresh } = useApi<{ total: number; logs: TAuditRow[] }>(`/api/v1/tenant/audit-logs?${params.toString()}`, [page, search])

  const columns: Column<TAuditRow>[] = [
    { key: "when", header: "When", sortValue: (r) => r.createdAt, render: (r) => <span className="whitespace-nowrap text-xs text-muted-foreground">{fmtDateTime(r.createdAt)}</span> },
    { key: "actor", header: "Actor", render: (r) => <div><p className="text-sm font-medium">{r.actorEmail}</p><p className="text-xs text-muted-foreground">{r.actorRole}</p></div> },
    { key: "action", header: "Action", render: (r) => <span className="rounded bg-muted px-1.5 py-0.5 font-mono text-xs text-foreground">{r.action}</span> },
    { key: "entity", header: "Entity", hideOnMobile: true, render: (r) => <span className="text-xs text-muted-foreground">{r.entityType || "—"}</span> },
    { key: "meta", header: "Detail", hideOnMobile: true, render: (r) => r.meta ? <span className="block max-w-xs truncate font-mono text-xs text-muted-foreground">{JSON.stringify(r.meta)}</span> : null },
  ]
  return (
    <div className="space-y-5">
      <PageHeader title="Audit logs" description="Workspace activity — who did what, when. Click any row for full metadata." breadcrumbs={["Admin", "Audit logs"]} />
      <DataTable
        columns={columns}
        rows={data?.logs || []}
        loading={loading}
        error={error}
        onRetry={refresh}
        onRowClick={setSelected}
        server={{
          total: data?.total ?? 0,
          page,
          pageSize,
          search,
          onSearchChange: (v) => { setSearch(v); setPage(1) },
          filterValues: {},
          onFilterChange: () => {},
          onPageChange: setPage,
        }}
        emptyTitle="No audit events"
      />
      <Dialog open={!!selected} onOpenChange={(v) => !v && setSelected(null)}>
        <DialogContent className="sm:max-w-lg">
          <DialogHeader>
            <DialogTitle className="font-mono text-sm">{selected?.action}</DialogTitle>
          </DialogHeader>
          {selected && (
            <div className="space-y-2 text-xs">
              <p className="text-muted-foreground">
                <strong>Actor:</strong> {selected.actorEmail} ({selected.actorRole || "—"}) · <strong>When:</strong> {fmtDateTime(selected.createdAt)}
              </p>
              {selected.entityType && (
                <p className="text-muted-foreground">
                  <strong>Entity:</strong> {selected.entityType} {selected.entityId ? `(${selected.entityId})` : ""}
                </p>
              )}
              <pre className="custom-scrollbar max-h-72 overflow-auto rounded-md border border-border bg-muted/40 p-3 font-mono text-xs text-foreground">
                {selected.meta ? JSON.stringify(selected.meta, null, 2) : "No metadata"}
              </pre>
            </div>
          )}
        </DialogContent>
      </Dialog>
    </div>
  )
}
