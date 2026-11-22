"use client"
// Platform admin — platform users, audit logs, global settings, monitoring
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Switch } from "@/components/ui/switch"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { fmtDateTime } from "@/lib/client/format"
import { PageHeader, StatusBadge, DataTable, ErrorState, LoadingRows, type Column } from "@/components/hrms/primitives"
import { Plus, Loader2, ShieldCheck, ScrollText, Activity, Database, Mail, Flag } from "lucide-react"

// ---------------- platform users ----------------
interface PlatformUserRow { id: string; email: string; name: string; role: string; status: string; lastLoginAt: string | null; createdAt: string }

export function PlatformUsersPage() {
  const { data, loading, error, refresh } = useApi<{ users: PlatformUserRow[] }>("/api/v1/platform/users")
  const [createOpen, setCreateOpen] = useState(false)
  const [form, setForm] = useState({ email: "", name: "", role: "SUPPORT", password: "" })
  const [working, setWorking] = useState(false)

  const submit = async () => {
    setWorking(true)
    try {
      await mutate("/api/v1/platform/users", "POST", form)
      toast.success("Platform user created")
      setCreateOpen(false)
      setForm({ email: "", name: "", role: "SUPPORT", password: "" })
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }

  const changeRole = async (userId: string, role: string) => {
    try {
      await mutate("/api/v1/platform/users", "PATCH", { userId, role })
      toast.success("Role updated")
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    }
  }

  const toggleStatus = async (u: PlatformUserRow) => {
    try {
      await mutate("/api/v1/platform/users", "PATCH", { userId: u.id, status: u.status === "ACTIVE" ? "SUSPENDED" : "ACTIVE" })
      toast.success(u.status === "ACTIVE" ? "User suspended" : "User activated")
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    }
  }

  const columns: Column<PlatformUserRow>[] = [
    { key: "name", header: "User", sortValue: (r) => r.name, render: (r) => <div><p className="font-medium text-stone-900">{r.name}</p><p className="text-xs text-stone-500">{r.email}</p></div> },
    {
      key: "role", header: "Role",
      render: (r) => (
        <Select value={r.role} onValueChange={(v) => changeRole(r.id, v)}>
          <SelectTrigger className="h-8 w-[150px] border-stone-200 text-sm"><SelectValue /></SelectTrigger>
          <SelectContent>
            <SelectItem value="SUPER_ADMIN">Super Admin</SelectItem>
            <SelectItem value="SUPPORT">Support Agent</SelectItem>
            <SelectItem value="FINANCE">Finance</SelectItem>
          </SelectContent>
        </Select>
      ),
    },
    { key: "status", header: "Status", render: (r) => <StatusBadge status={r.status} /> },
    { key: "lastLogin", header: "Last login", hideOnMobile: true, render: (r) => <span className="whitespace-nowrap text-xs tabular-nums text-stone-500">{r.lastLoginAt ? fmtDateTime(r.lastLoginAt) : "never"}</span> },
    { key: "actions", header: "", render: (r) => (
      <Button variant="outline" size="sm" className="h-8 border-stone-200 px-3 text-xs text-stone-700" disabled={r.status === "ACTIVE" && r.role === "SUPER_ADMIN" && (data?.users.filter((x) => x.role === "SUPER_ADMIN" && x.status === "ACTIVE").length || 0) <= 1} onClick={() => toggleStatus(r)}>
        {r.status === "ACTIVE" ? "Suspend" : "Activate"}
      </Button>
    ), className: "text-right" },
  ]

  return (
    <div className="space-y-5">
      <PageHeader
        title="Platform users"
        description="Super admins, support agents and finance — identities separate from tenant users."
        actions={<Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => setCreateOpen(true)}><Plus className="mr-1.5 h-4 w-4" />Add platform user</Button>}
      />
      <DataTable columns={columns} rows={data?.users || []} loading={loading} error={error} onRetry={refresh}
        searchKeys={(r) => `${r.name} ${r.email} ${r.role}`} pageSize={10} emptyTitle="No platform users" />
      <Dialog open={createOpen} onOpenChange={setCreateOpen}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader><DialogTitle>Add platform user</DialogTitle></DialogHeader>
          <div className="grid gap-3.5 py-1">
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1"><Label>Name</Label><Input value={form.name} onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))} className="border-stone-200" /></div>
              <div className="space-y-1"><Label>Email</Label><Input type="email" value={form.email} onChange={(e) => setForm((f) => ({ ...f, email: e.target.value }))} className="border-stone-200" /></div>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1">
                <Label>Role</Label>
                <Select value={form.role} onValueChange={(v) => setForm((f) => ({ ...f, role: v }))}>
                  <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                  <SelectContent><SelectItem value="SUPER_ADMIN">Super Admin</SelectItem><SelectItem value="SUPPORT">Support Agent</SelectItem><SelectItem value="FINANCE">Finance</SelectItem></SelectContent>
                </Select>
              </div>
              <div className="space-y-1"><Label>Password</Label><Input value={form.password} onChange={(e) => setForm((f) => ({ ...f, password: e.target.value }))} className="border-stone-200" placeholder="min 8 chars" /></div>
            </div>
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setCreateOpen(false)} disabled={working}>Cancel</Button>
            <Button onClick={submit} disabled={working || !form.email || !form.name || form.password.length < 8} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Create</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  )
}

// ---------------- audit logs ----------------
interface AuditRow { id: string; actorEmail: string; actorRole: string | null; action: string; entityType: string | null; entityId: string | null; tenantSlug: string | null; meta: Record<string, unknown> | null; createdAt: string }

export function AuditLogsPage() {
  const { data, loading, error, refresh } = useApi<{ total: number; logs: AuditRow[] }>("/api/v1/platform/audit-logs?pageSize=50")
  const columns: Column<AuditRow>[] = [
    { key: "when", header: "When", sortValue: (r) => r.createdAt, render: (r) => <span className="whitespace-nowrap text-xs tabular-nums text-stone-500">{fmtDateTime(r.createdAt)}</span> },
    { key: "actor", header: "Actor", render: (r) => <div><p className="text-sm font-medium text-stone-900">{r.actorEmail}</p><p className="text-xs text-stone-500">{r.actorRole ?? "—"}</p></div> },
    { key: "action", header: "Action", render: (r) => <span className="rounded-md bg-stone-100 px-1.5 py-0.5 font-mono text-xs text-stone-700">{r.action}</span> },
    { key: "tenant", header: "Tenant", hideOnMobile: true, render: (r) => r.tenantSlug ? <span className="text-sm font-medium text-stone-700">{r.tenantSlug}</span> : <span className="text-stone-400">—</span> },
    { key: "entity", header: "Entity", hideOnMobile: true, render: (r) => <span className="text-xs text-stone-500">{r.entityType ? `${r.entityType}${r.entityId ? ` · ${r.entityId.slice(0, 10)}` : ""}` : "—"}</span> },
    { key: "meta", header: "", hideOnMobile: true, render: (r) => r.meta ? <span className="font-mono text-xs text-stone-500">{JSON.stringify(r.meta).slice(0, 40)}…</span> : null },
  ]
  return (
    <div className="space-y-5">
      <PageHeader title="Audit logs" description="Every privileged platform action, recorded immutably." />
      <DataTable columns={columns} rows={data?.logs || []} loading={loading} error={error} onRetry={refresh}
        searchKeys={(r) => `${r.actorEmail} ${r.action} ${r.tenantSlug || ""}`} pageSize={15} emptyTitle="No audit events" />
    </div>
  )
}

// ---------------- global settings ----------------
interface GlobalSettings {
  brandName: string; supportEmail: string; rootDomain: string
  email: { provider: string; fromAddress: string; configured: boolean }
  notifications: { leaveRequests: boolean; payrollEvents: boolean; announcements: boolean }
  featureFlags: { ess: boolean; recruitment: boolean; performance: boolean; documents: boolean; payrollIndia: boolean }
  maintenanceMode: boolean
}

// Domain labels for raw flag keys — "ess" alone reads as noise in the UI.
const FLAG_LABELS: Record<string, string> = {
  ess: "Employee self-service",
  recruitment: "Recruitment",
  performance: "Performance reviews",
  documents: "Documents",
  payrollIndia: "Payroll (India)",
}

export function PlatformSettingsPage() {
  const { data, loading, error, refresh } = useApi<{ settings: GlobalSettings }>("/api/v1/platform/settings")
  const [form, setForm] = useState<GlobalSettings | null>(null)
  const [saving, setSaving] = useState(false)
  const loaded = data?.settings
  if (loaded && !form) setForm(loaded)

  if (loading && !form) return <LoadingRows rows={8} />
  if (error || !form) return <ErrorState message={error || "Failed to load settings"} onRetry={refresh} />

  const save = async () => {
    setSaving(true)
    try {
      await mutate("/api/v1/platform/settings", "PUT", form)
      toast.success("Platform settings saved")
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed to save")
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="max-w-3xl space-y-5">
      <PageHeader title="Platform configuration" description="Global branding, email, notifications, feature flags and maintenance mode." />
      <div className="space-y-4 rounded-lg border border-stone-200 bg-white p-5">
        <h3 className="flex items-center gap-2 text-sm font-semibold tracking-tight"><ShieldCheck className="h-4 w-4 text-emerald-700" />Branding & domain</h3>
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
          <div className="space-y-1"><Label>Brand name</Label><Input value={form.brandName} onChange={(e) => setForm({ ...form, brandName: e.target.value })} className="border-stone-200" /></div>
          <div className="space-y-1"><Label>Root domain</Label><Input value={form.rootDomain} onChange={(e) => setForm({ ...form, rootDomain: e.target.value })} className="border-stone-200" /></div>
          <div className="space-y-1"><Label>Support email</Label><Input value={form.supportEmail} onChange={(e) => setForm({ ...form, supportEmail: e.target.value })} className="border-stone-200" /></div>
        </div>
      </div>
      <div className="space-y-4 rounded-lg border border-stone-200 bg-white p-5">
        <h3 className="flex items-center gap-2 text-sm font-semibold tracking-tight"><Mail className="h-4 w-4 text-emerald-700" />Email delivery</h3>
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
          <div className="space-y-1"><Label>Provider</Label><Input value={form.email.provider} onChange={(e) => setForm({ ...form, email: { ...form.email, provider: e.target.value } })} className="border-stone-200" /></div>
          <div className="space-y-1"><Label>From address</Label><Input value={form.email.fromAddress} onChange={(e) => setForm({ ...form, email: { ...form.email, fromAddress: e.target.value } })} className="border-stone-200" /></div>
          <label className="flex cursor-pointer items-center justify-between rounded-md border border-stone-200 px-3 py-2 text-sm transition-colors duration-150 hover:border-stone-300">
            <span>Configured</span>
            <Switch checked={form.email.configured} onCheckedChange={(v) => setForm({ ...form, email: { ...form.email, configured: v } })} />
          </label>
        </div>
        <p className="text-xs text-stone-500">Transactional emails (invitations, approvals, payslip alerts) route through this provider. In the sandbox, emails are simulated.</p>
      </div>
      <div className="space-y-4 rounded-lg border border-stone-200 bg-white p-5">
        <h3 className="flex items-center gap-2 text-sm font-semibold tracking-tight"><Flag className="h-4 w-4 text-emerald-700" />Feature flags</h3>
        <div className="grid grid-cols-2 gap-3 sm:grid-cols-3">
          {Object.entries(form.featureFlags).map(([k, v]) => (
            <label key={k} className="flex cursor-pointer items-center justify-between rounded-md border border-stone-200 px-3 py-2 text-sm transition-colors duration-150 hover:border-stone-300">
              <span>{FLAG_LABELS[k] ?? k.replace(/([A-Z])/g, " $1").toLowerCase()}</span>
              <Switch checked={v} onCheckedChange={(nv) => setForm({ ...form, featureFlags: { ...form.featureFlags, [k]: nv } })} />
            </label>
          ))}
        </div>
      </div>
      <div className="flex items-center justify-between rounded-lg border border-amber-200 bg-amber-50 p-5">
        <div>
          <h3 className="text-sm font-semibold tracking-tight text-amber-900">Maintenance mode</h3>
          <p className="mt-1 text-xs text-amber-700">Blocks tenant logins during platform maintenance windows.</p>
        </div>
        <Switch checked={form.maintenanceMode} onCheckedChange={(v) => setForm({ ...form, maintenanceMode: v })} />
      </div>
      <div className="flex justify-end">
        <Button onClick={save} disabled={saving} className="bg-emerald-700 hover:bg-emerald-800">{saving ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Save settings</Button>
      </div>
    </div>
  )
}

// ---------------- monitoring ----------------
interface HealthData {
  health: { status: string; uptimeSeconds: number; checkedAt: string; services: Array<{ name: string; status: string; latencyMs?: number; note?: string }> }
  metrics: { tenants: number; sessions: number; expiredSessions: number; platformEvents24h: number; errorEvents24h: number; nodeVersion: string; memoryMB: number }
}

export function MonitoringPage() {
  const { data, loading, error, refresh } = useApi<HealthData>("/api/v1/platform/health")
  if (loading) return <LoadingRows rows={6} />
  if (error || !data) return <ErrorState message={error || "Failed to load health"} onRetry={refresh} />

  return (
    <div className="space-y-5">
      <PageHeader title="Monitoring" description="System health, usage metrics and background job status." actions={<Button variant="outline" size="sm" className="border-stone-200 text-stone-700" onClick={refresh}>Refresh</Button>} />
      <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
        <div className="rounded-lg border border-stone-200 bg-white p-4">
          <p className="text-[11px] font-medium uppercase tracking-wide text-stone-500">Overall status</p>
          <p className={`mt-2 flex items-center gap-1.5 text-xl font-semibold tracking-tight ${data.health.status === "operational" ? "text-emerald-700" : "text-amber-700"}`}>
            <span className={`h-2 w-2 rounded-full ${data.health.status === "operational" ? "bg-emerald-600" : "bg-amber-600"}`} />
            {data.health.status}
          </p>
        </div>
        <div className="rounded-lg border border-stone-200 bg-white p-4"><p className="text-[11px] font-medium uppercase tracking-wide text-stone-500">Uptime</p><p className="mt-2 text-xl font-semibold tracking-tight tabular-nums">{Math.floor(data.health.uptimeSeconds / 60)}m {data.health.uptimeSeconds % 60}s</p></div>
        <div className="rounded-lg border border-stone-200 bg-white p-4"><p className="text-[11px] font-medium uppercase tracking-wide text-stone-500">Active sessions</p><p className="mt-2 text-xl font-semibold tracking-tight tabular-nums">{data.metrics.sessions}</p></div>
        <div className="rounded-lg border border-stone-200 bg-white p-4"><p className="text-[11px] font-medium uppercase tracking-wide text-stone-500">Memory / Node</p><p className="mt-2 text-xl font-semibold tracking-tight tabular-nums">{data.metrics.memoryMB} MB · {data.metrics.nodeVersion.replace("v", "")}</p></div>
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        <div className="rounded-lg border border-stone-200 bg-white p-5">
          <h3 className="mb-3 flex items-center gap-2 text-sm font-semibold tracking-tight"><Activity className="h-4 w-4 text-emerald-700" />Services</h3>
          <ul className="divide-y divide-stone-100">
            {data.health.services.map((s) => (
              <li key={s.name} className="flex items-center justify-between gap-2 py-2.5 text-sm first:pt-0 last:pb-0">
                <div><p className="font-medium text-stone-900">{s.name}</p>{s.note && <p className="text-xs text-stone-500">{s.note}</p>}</div>
                <div className="flex shrink-0 items-center gap-2">
                  {s.latencyMs !== undefined && s.latencyMs >= 0 && <span className="text-xs tabular-nums text-stone-500">{s.latencyMs}ms</span>}
                  <StatusBadge status={s.status === "operational" ? "ACTIVE" : s.status === "down" ? "FAILED" : "DRAFT"} label={s.status} />
                </div>
              </li>
            ))}
          </ul>
        </div>
        <div className="rounded-lg border border-stone-200 bg-white p-5">
          <h3 className="mb-3 flex items-center gap-2 text-sm font-semibold tracking-tight"><Database className="h-4 w-4 text-emerald-700" />Usage (24h)</h3>
          <ul className="divide-y divide-stone-100 text-sm">
            <li className="flex items-center justify-between py-2.5 first:pt-0 last:pb-0"><span className="text-stone-600">Tenants</span><span className="font-medium tabular-nums text-stone-900">{data.metrics.tenants}</span></li>
            <li className="flex items-center justify-between py-2.5"><span className="text-stone-600">Expired sessions</span><span className="font-medium tabular-nums text-stone-900">{data.metrics.expiredSessions}</span></li>
            <li className="flex items-center justify-between py-2.5"><span className="text-stone-600">Platform events</span><span className="font-medium tabular-nums text-stone-900">{data.metrics.platformEvents24h}</span></li>
            <li className="flex items-center justify-between py-2.5 last:pb-0"><span className="text-stone-600">Error events</span><span className="font-medium tabular-nums text-rose-600">{data.metrics.errorEvents24h}</span></li>
          </ul>
          <div className="mt-4 rounded-md bg-stone-50 p-3 text-xs text-stone-500 ring-1 ring-inset ring-stone-200">
            <p className="flex items-start gap-1.5"><ScrollText className="mt-0.5 h-3.5 w-3.5 shrink-0" />Background jobs: payroll processing runs synchronously in this deployment; queue-based workers are documented for production.</p>
          </div>
        </div>
      </div>
    </div>
  )
}
