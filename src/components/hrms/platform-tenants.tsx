"use client"
// Platform admin — organizations (tenants): list, create/provision, detail with lifecycle actions.
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Badge } from "@/components/ui/badge"
import { Card, CardContent } from "@/components/ui/card"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { fmtDate, fmtDateTime, money } from "@/lib/client/format"
import { PageHeader, StatusBadge, DataTable, ConfirmDialog, StatCard, LoadingRows, ErrorState, EmptyState, type Column } from "@/components/hrms/primitives"
import { Plus, Building2, Users, ArrowLeft, Ban, CircleCheck, Trash2, RotateCcw, KeyRound, ExternalLink, Globe, Loader2 } from "lucide-react"

interface TenantRow {
  id: string; slug: string; name: string; status: string; ownerEmail: string; ownerName: string
  createdAt: string; plan: string | null; planCode: string | null; subscriptionStatus: string | null
  billingCycle: string | null; trialEndsAt: string | null; renewsAt: string | null
  employees: number; users: number
}

const PLANS = ["STARTER", "PROFESSIONAL", "BUSINESS", "ENTERPRISE"]

export function TenantListPage({ onOpen, onCreate }: { onOpen: (id: string) => void; onCreate: () => void }) {
  const [createOpen, setCreateOpen] = useState(false)
  const { data, loading, error, refresh } = useApi<{ total: number; tenants: TenantRow[] }>("/api/v1/platform/tenants?pageSize=100")

  const columns: Column<TenantRow>[] = [
    {
      key: "name", header: "Organization", sortValue: (r) => r.name,
      render: (r) => (
        <div className="min-w-0">
          <p className="truncate font-medium text-stone-900">{r.name}</p>
          <p className="flex items-center gap-1 text-xs text-stone-400"><Globe className="h-3 w-3" />{r.slug}.meridianhr.io</p>
        </div>
      ),
    },
    { key: "status", header: "Status", sortValue: (r) => r.status, render: (r) => <StatusBadge status={r.status} /> },
    { key: "plan", header: "Plan", hideOnMobile: true, render: (r) => (
      <div>
        <p className="text-sm">{r.plan || "—"}</p>
        {r.subscriptionStatus && <p className="text-xs text-stone-400">{r.subscriptionStatus.toLowerCase()}</p>}
      </div>
    ) },
    { key: "employees", header: "Employees", sortValue: (r) => r.employees, hideOnMobile: true, render: (r) => <span className="tabular-nums">{r.employees}</span> },
    { key: "ownerEmail", header: "Owner", hideOnMobile: true, render: (r) => <span className="text-sm text-stone-600">{r.ownerEmail}</span> },
    { key: "createdAt", header: "Created", sortValue: (r) => r.createdAt, hideOnMobile: true, render: (r) => <span className="text-xs text-stone-500">{fmtDate(r.createdAt)}</span> },
    { key: "actions", header: "", render: () => <span className="text-xs font-medium text-emerald-700">Manage →</span>, className: "text-right" },
  ]

  const stats = data?.tenants || []
  return (
    <div className="space-y-5">
      <PageHeader
        title="Organizations"
        description="Every tenant workspace on the platform. Provision, suspend, restore or inspect."
        actions={<Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => setCreateOpen(true)}><Plus className="mr-1.5 h-4 w-4" />Create organization</Button>}
      />
      <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
        <StatCard label="Total" value={stats.length} icon={<Building2 className="h-5 w-5" />} />
        <StatCard label="Active" value={stats.filter((t) => t.status === "ACTIVE").length} tone="positive" />
        <StatCard label="Trialing" value={stats.filter((t) => t.status === "TRIALING").length} tone="warning" />
        <StatCard label="Suspended / Deleted" value={stats.filter((t) => t.status === "SUSPENDED" || t.status === "DELETED").length} tone="danger" />
      </div>
      <DataTable
        columns={columns} rows={stats} loading={loading} error={error} onRetry={refresh}
        searchKeys={(r) => `${r.name} ${r.slug} ${r.ownerEmail}`}
        filters={[{ key: "status", label: "status", options: ["ACTIVE", "TRIALING", "SUSPENDED", "DELETED"].map((v) => ({ value: v, label: v.charAt(0) + v.slice(1).toLowerCase() })) }]}
        onRowClick={(row) => onOpen(row.id)} pageSize={10}
        emptyTitle="No organizations" emptyDescription="Provision your first tenant workspace." emptyAction={<Button size="sm" onClick={() => setCreateOpen(true)}><Plus className="mr-1.5 h-4 w-4" />Create organization</Button>}
      />
      <CreateTenantDialog open={createOpen} onOpenChange={setCreateOpen} onCreated={() => { refresh(); }} />
    </div>
  )
}

// ---------------- create + provision ----------------
export function CreateTenantDialog({ open, onOpenChange, onCreated }: { open: boolean; onOpenChange: (v: boolean) => void; onCreated?: () => void }) {
  const [form, setForm] = useState({ name: "", slug: "", ownerName: "", ownerEmail: "", password: "", planCode: "PROFESSIONAL", trial: true })
  const [slugState, setSlugState] = useState<{ checking: boolean; available: boolean | null; error: string | null }>({ checking: false, available: null, error: null })
  const [submitting, setSubmitting] = useState(false)

  const set = (k: string, v: string | boolean) => setForm((f) => ({ ...f, [k]: v }))

  // slug availability
  useState(() => 0)
  const checkSlug = async (slug: string) => {
    if (!slug) { setSlugState({ checking: false, available: null, error: null }); return }
    setSlugState({ checking: true, available: null, error: null })
    try {
      const res = await fetch(`/api/v1/auth/slugs/${encodeURIComponent(slug)}`)
      const data = await res.json()
      setSlugState({ checking: false, available: data.available, error: data.error })
    } catch {
      setSlugState({ checking: false, available: null, error: "Check failed" })
    }
  }

  const submit = async () => {
    setSubmitting(true)
    try {
      const res = await mutate<{ message: string }>("/api/v1/platform/tenants", "POST", form)
      toast.success(res.message || "Workspace provisioned")
      onOpenChange(false)
      setForm({ name: "", slug: "", ownerName: "", ownerEmail: "", password: "", planCode: "PROFESSIONAL", trial: true })
      onCreated?.()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Provisioning failed")
    } finally {
      setSubmitting(false)
    }
  }

  const slugOk = slugState.available === true && /^[a-z0-9][a-z0-9-]{1,29}$/.test(form.slug)
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Provision a tenant workspace</DialogTitle>
        </DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>Organization name</Label><Input value={form.name} onChange={(e) => set("name", e.target.value)} placeholder="Acme Industries" className="border-stone-200" /></div>
            <div className="space-y-1">
              <Label>Subdomain</Label>
              <Input value={form.slug} onChange={(e) => { const v = e.target.value.toLowerCase().replace(/[^a-z0-9-]/g, "").slice(0, 30); set("slug", v); checkSlug(v) }} placeholder="acme" className="border-stone-200" />
              <div className="min-h-[16px] text-[11px]" aria-live="polite">
                {slugState.checking ? <span className="text-stone-400">Checking…</span> : slugOk ? <span className="text-emerald-700">Available</span> : form.slug && slugState.available === false ? <span className="text-rose-600">{slugState.error}</span> : null}
              </div>
            </div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>Owner name</Label><Input value={form.ownerName} onChange={(e) => set("ownerName", e.target.value)} className="border-stone-200" /></div>
            <div className="space-y-1"><Label>Owner email</Label><Input type="email" value={form.ownerEmail} onChange={(e) => set("ownerEmail", e.target.value)} className="border-stone-200" /></div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>Initial admin password</Label><Input value={form.password} onChange={(e) => set("password", e.target.value)} placeholder="min 8 characters" className="border-stone-200" /></div>
            <div className="space-y-1">
              <Label>Plan</Label>
              <Select value={form.planCode} onValueChange={(v) => set("planCode", v)}>
                <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent>{PLANS.map((p) => <SelectItem key={p} value={p}>{p.charAt(0) + p.slice(1).toLowerCase()}</SelectItem>)}</SelectContent>
              </Select>
            </div>
          </div>
          <label className="flex items-center gap-2 text-sm text-stone-600">
            <input type="checkbox" checked={form.trial} onChange={(e) => set("trial", e.target.checked)} className="h-4 w-4 rounded border-stone-300" />
            Start on trial (if plan supports it)
          </label>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={submitting}>Cancel</Button>
          <Button onClick={submit} disabled={submitting || !slugOk || !form.name || !form.ownerEmail || form.password.length < 8} className="bg-emerald-700 hover:bg-emerald-800">
            {submitting ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null} Provision workspace
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

// ---------------- tenant detail ----------------
interface TenantDetail {
  tenant: { id: string; slug: string; name: string; status: string; ownerName: string; ownerEmail: string; createdAt: string; provisionedAt: string; customDomain: string | null; branding: Record<string, unknown>; deletedAt: string | null }
  subscription: { id: string; status: string; billingCycle: string; trialEndsAt: string | null; renewsAt: string | null; plan: { id: string; name: string; code: string; priceMonthly: number; features: string[] } } | null
  usage: { employees: number; users: number; documents: number; attendanceRecords: number; platformEvents: number }
  users: Array<{ id: string; email: string; name: string; role: string; status: string; lastLoginAt: string | null; createdAt: string }>
  auditLogs: Array<{ id: string; actorEmail: string; action: string; createdAt: string; entityType: string | null }>
  payments: Array<{ id: string; invoiceNumber: string; amount: number; status: string; provider: string; paidAt: string | null; createdAt: string; failureReason: string | null }>
}

export function TenantDetailPage({ id, onBack }: { id: string; onBack: () => void }) {
  const { data, loading, error, refresh } = useApi<TenantDetail>(`/api/v1/platform/tenants/${id}`)
  const [confirm, setConfirm] = useState<{ action: string; title: string; description: string; destructive?: boolean; userId?: string } | null>(null)
  const [working, setWorking] = useState(false)

  const runAction = async () => {
    if (!confirm) return
    setWorking(true)
    try {
      const res = await mutate<{ message?: string; tempPassword?: string }>(`/api/v1/platform/tenants/${id}/actions`, "POST", { action: confirm.action, userId: confirm.userId })
      if (res.tempPassword) {
        toast.success("Access reset", { description: `Temporary password: ${res.tempPassword}`, duration: 12000 })
      } else {
        toast.success(res.message || "Done")
      }
      setConfirm(null)
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Action failed")
    } finally {
      setWorking(false)
    }
  }

  if (loading) return <div className="space-y-4"><LoadingRows rows={8} /></div>
  if (error || !data) return <ErrorState message={error || "Not found"} onRetry={refresh} />

  const t = data.tenant
  const sub = data.subscription
  const lifecycleActions = []
  if (t.status === "ACTIVE" || t.status === "TRIALING") {
    lifecycleActions.push({ key: "suspend", label: "Suspend", icon: Ban, destructive: true, title: "Suspend this workspace?", description: "All sessions are terminated immediately and users are locked out. Data is preserved." })
  }
  if (t.status === "SUSPENDED") {
    lifecycleActions.push({ key: "activate", label: "Activate", icon: CircleCheck, destructive: false, title: "Activate this workspace?", description: "Users regain access immediately." })
  }
  if (t.status === "DELETED") {
    lifecycleActions.push({ key: "restore", label: "Restore", icon: RotateCcw, destructive: false, title: "Restore this workspace?", description: "The tenant will be restored in a suspended state." })
  }
  if (t.status !== "DELETED") {
    lifecycleActions.push({ key: "delete", label: "Delete", icon: Trash2, destructive: true, title: "Delete this workspace?", description: "Soft-delete (recoverable). All sessions are terminated and access is revoked." })
  }

  return (
    <div className="space-y-5">
      <button onClick={onBack} className="inline-flex items-center gap-1.5 text-sm text-stone-500 hover:text-stone-900"><ArrowLeft className="h-4 w-4" />All organizations</button>
      <PageHeader
        title={t.name}
        description={`${t.slug}.meridianhr.io${t.customDomain ? ` · custom: ${t.customDomain}` : ""}`}
        breadcrumbs={["Organizations", t.slug]}
        actions={
          <div className="flex flex-wrap gap-2">
            <a href={`#/${t.slug === "acme" || t.slug === "technova" || t.slug === "northwind" ? "" : ""}`} className="hidden" aria-hidden />
            <Button variant="outline" size="sm" className="border-stone-200" onClick={() => window.open(`https://${t.slug}.meridianhr.io`, "_blank")} disabled>
              <ExternalLink className="mr-1.5 h-4 w-4" />Visit subdomain
            </Button>
            {lifecycleActions.map((a) => (
              <Button key={a.key} variant={a.key === "delete" || a.key === "suspend" ? "destructive" : "outline"} size="sm"
                onClick={() => setConfirm({ action: a.key, title: a.title!, description: a.description!, destructive: a.destructive })}>
                <a.icon className="mr-1.5 h-4 w-4" />{a.label}
              </Button>
            ))}
          </div>
        }
      />

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-3">
        <Card className="border-stone-200 shadow-none lg:col-span-2">
          <CardContent className="p-5">
            <div className="flex flex-wrap items-center gap-2">
              <StatusBadge status={t.status} />
              {sub && <Badge variant="outline" className="border-stone-300 text-stone-600">{sub.plan.name} · {sub.billingCycle.toLowerCase()}</Badge>}
              {sub?.status && <StatusBadge status={sub.status} />}
              {sub?.trialEndsAt && <span className="text-xs text-amber-700">trial ends {fmtDate(sub.trialEndsAt)}</span>}
              {sub?.renewsAt && <span className="text-xs text-stone-400">renews {fmtDate(sub.renewsAt)}</span>}
            </div>
            <dl className="mt-5 grid grid-cols-2 gap-x-6 gap-y-4 sm:grid-cols-4">
              <div><dt className="text-xs text-stone-400">Employees</dt><dd className="mt-0.5 text-lg font-semibold tabular-nums">{data.usage.employees}</dd></div>
              <div><dt className="text-xs text-stone-400">Workspace users</dt><dd className="mt-0.5 text-lg font-semibold tabular-nums">{data.usage.users}</dd></div>
              <div><dt className="text-xs text-stone-400">Documents</dt><dd className="mt-0.5 text-lg font-semibold tabular-nums">{data.usage.documents}</dd></div>
              <div><dt className="text-xs text-stone-400">Attendance records</dt><dd className="mt-0.5 text-lg font-semibold tabular-nums">{data.usage.attendanceRecords}</dd></div>
              <div><dt className="text-xs text-stone-400">Owner</dt><dd className="mt-0.5 truncate text-sm">{t.ownerName} · {t.ownerEmail}</dd></div>
              <div><dt className="text-xs text-stone-400">Provisioned</dt><dd className="mt-0.5 text-sm">{fmtDate(t.provisionedAt)}</dd></div>
              <div><dt className="text-xs text-stone-400">Monthly fee</dt><dd className="mt-0.5 text-sm">{sub ? money(sub.plan.priceMonthly * data.usage.employees) : "—"}</dd></div>
              <div><dt className="text-xs text-stone-400">Platform events</dt><dd className="mt-0.5 text-sm tabular-nums">{data.usage.platformEvents}</dd></div>
            </dl>
            {t.status === "DELETED" && <p className="mt-4 rounded-md bg-stone-50 px-3 py-2 text-xs text-stone-500 ring-1 ring-inset ring-stone-200">Deleted {fmtDateTime(t.deletedAt)} — restorable.</p>}
          </CardContent>
        </Card>

        <Card className="border-stone-200 shadow-none">
          <CardContent className="p-5">
            <h3 className="text-sm font-semibold">Workspace users</h3>
            <p className="mb-3 text-xs text-stone-400">Reset access generates a one-time temporary password.</p>
            <ul className="max-h-64 space-y-2 overflow-y-auto pr-1">
              {data.users.map((u) => (
                <li key={u.id} className="flex items-center justify-between gap-2 rounded-md border border-stone-100 px-3 py-2">
                  <div className="min-w-0">
                    <p className="truncate text-sm font-medium">{u.name}</p>
                    <p className="truncate text-xs text-stone-400">{u.email} · {u.role.replace(/_/g, " ")}</p>
                  </div>
                  <Button variant="outline" size="sm" className="h-7 shrink-0 text-xs" onClick={() => setConfirm({ action: "reset-admin", userId: u.id, title: `Reset access for ${u.email}?`, description: "Their sessions are terminated and a temporary password is generated.", destructive: false })}>
                    <KeyRound className="mr-1 h-3.5 w-3.5" />Reset
                  </Button>
                </li>
              ))}
            </ul>
          </CardContent>
        </Card>
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        <Card className="border-stone-200 shadow-none">
          <CardContent className="p-5">
            <h3 className="mb-3 text-sm font-semibold">Recent payments</h3>
            {data.payments.length === 0 ? <EmptyState title="No payments" /> : (
              <ul className="divide-y divide-stone-100">
                {data.payments.map((p) => (
                  <li key={p.id} className="flex items-center justify-between py-2.5 text-sm">
                    <div><p className="font-medium">{p.invoiceNumber}</p><p className="text-xs text-stone-400">{p.provider} · {p.failureReason || (p.paidAt ? `paid ${fmtDate(p.paidAt)}` : fmtDate(p.createdAt))}</p></div>
                    <div className="text-right"><p className="font-medium tabular-nums">{money(p.amount)}</p><StatusBadge status={p.status} /></div>
                  </li>
                ))}
              </ul>
            )}
          </CardContent>
        </Card>
        <Card className="border-stone-200 shadow-none">
          <CardContent className="p-5">
            <h3 className="mb-3 text-sm font-semibold">Recent workspace activity</h3>
            {data.auditLogs.length === 0 ? <EmptyState title="No workspace activity" /> : (
              <ul className="max-h-56 space-y-1.5 overflow-y-auto pr-1 text-sm">
                {data.auditLogs.map((l) => (
                  <li key={l.id} className="flex items-center justify-between gap-2 py-1">
                    <span className="min-w-0 truncate"><span className="text-stone-500">{l.actorEmail}</span> <span className="font-medium">{l.action.replace(/[._]/g, " ")}</span></span>
                    <span className="shrink-0 text-xs text-stone-400">{fmtDateTime(l.createdAt)}</span>
                  </li>
                ))}
              </ul>
            )}
          </CardContent>
        </Card>
      </div>

      <ConfirmDialog
        open={!!confirm} onOpenChange={(v) => !v && setConfirm(null)}
        title={confirm?.title || ""} description={confirm?.description}
        confirmLabel={confirm?.action} destructive={confirm?.destructive} loading={working} onConfirm={runAction}
      />
    </div>
  )
}
