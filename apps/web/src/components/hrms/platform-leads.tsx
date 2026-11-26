"use client"
// Platform admin — demo leads captured from the marketing site.
import { useState } from "react"
import { Mail, Phone, RefreshCw, Users } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { useApi } from "@/lib/client/api"
import { PageHeader, LoadingRows, EmptyState } from "@/components/hrms/primitives"
import { fmtDateTime } from "@/lib/client/format"

interface LeadLog {
  id: string
  actorEmail: string
  createdAt: string
  meta: {
    leadName?: string; email?: string; phone?: string; orgName?: string
    teamSize?: string; preferredSlot?: string; requestedAt?: string
    piiPurged?: boolean
  } | null
}

export function LeadsPage() {
  const { data, loading, error, refresh } = useApi<{ total: number; logs: LeadLog[] }>(
    "/api/v1/platform/audit-logs?action=lead.demo_requested&pageSize=100",
  )
  const [q, setQ] = useState("")

  // Rows past the retention window are anonymised in place; they stay in the
  // audit trail but are not leads any more.
  const leads = (data?.logs || []).filter((l) => {
    if (l.meta?.piiPurged) return false
    if (!q.trim()) return true
    const hay = `${l.meta?.leadName || ""} ${l.meta?.orgName || ""} ${l.meta?.email || ""} ${l.meta?.phone || ""}`.toLowerCase()
    return hay.includes(q.trim().toLowerCase())
  })

  return (
    <div className="space-y-5">
      <PageHeader
        title="Demo leads"
        description="Live-demo requests from the marketing site — newest first. Contact details are purged automatically after the retention window."
        breadcrumbs={["Customers", "Leads"]}
        actions={
          <div className="flex items-center gap-2">
            <Input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Search name, company, email…" className="h-9 w-56 border-stone-200" aria-label="Search leads" />
            <Button variant="outline" size="sm" className="border-stone-200" onClick={refresh}><RefreshCw className="mr-1.5 h-4 w-4" />Refresh</Button>
          </div>
        }
      />
      {loading && !data ? (
        <LoadingRows rows={5} />
      ) : error ? (
        <EmptyState title={error} />
      ) : leads.length === 0 ? (
        <EmptyState title="No demo leads yet" description="Requests from the landing page demo dialog appear here." />
      ) : (
        <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
          {leads.map((l) => (
            <div key={l.id} className="rounded-lg border border-stone-200 bg-white p-4">
              <div className="flex items-start justify-between gap-2">
                <div>
                  <p className="text-sm font-semibold text-stone-900">{l.meta?.leadName || l.actorEmail}</p>
                  <p className="text-xs text-stone-500">{l.meta?.orgName || "—"}</p>
                </div>
                <span className="rounded-full bg-emerald-50 px-2 py-0.5 text-[10px] font-semibold text-emerald-700 ring-1 ring-inset ring-emerald-200">
                  {l.meta?.teamSize || "—"}
                </span>
              </div>
              <div className="mt-3 space-y-1.5 text-xs text-stone-600">
                <a href={`mailto:${l.meta?.email || l.actorEmail}`} className="flex items-center gap-2 hover:text-emerald-700">
                  <Mail className="h-3.5 w-3.5 text-stone-400" />{l.meta?.email || l.actorEmail}
                </a>
                {l.meta?.phone && (
                  <a href={`tel:+91${l.meta.phone}`} className="flex items-center gap-2 hover:text-emerald-700">
                    <Phone className="h-3.5 w-3.5 text-stone-400" />+91 {l.meta.phone}
                  </a>
                )}
                <p className="flex items-center gap-2 text-stone-400">
                  <Users className="h-3.5 w-3.5" />Slot: {l.meta?.preferredSlot || "flexible"}
                </p>
              </div>
              <p className="mt-3 border-t border-stone-100 pt-2 text-[11px] text-stone-400">{fmtDateTime(l.createdAt)}</p>
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
