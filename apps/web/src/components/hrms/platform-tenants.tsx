"use client"
// Platform admin — organizations (tenants): list, create/provision, detail with lifecycle actions.
import { useEffect, useRef, useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogBody, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { fmtDate } from "@/lib/client/format"
import { PageHeader, StatusBadge, DataTable, StatCard, type Column } from "@/components/hrms/primitives"
import { Plus, Building2, Globe, Loader2 } from "lucide-react"

// Detail page lives in ./platform-tenants/tenant-detail.tsx; re-exported here
// so existing import paths from this module keep working.
export { TenantDetailPage } from "./platform-tenants/tenant-detail"

interface TenantRow {
  id: string; slug: string; name: string; status: string; ownerEmail: string; ownerName: string
  ownerPhone?: string | null; companySize?: string | null; industry?: string | null
  primaryFocus?: string | null; leadStatus?: string | null
  createdAt: string; plan: string | null; planCode: string | null; subscriptionStatus: string | null
  billingCycle: string | null; trialEndsAt: string | null; renewsAt: string | null
  employees: number; users: number
}

const PLANS = ["STARTER", "PROFESSIONAL", "BUSINESS"]

export function TenantListPage({ onOpen, onCreate }: { onOpen: (id: string) => void; onCreate: () => void }) {
  const [createOpen, setCreateOpen] = useState(false)
  const { data, loading, error, refresh } = useApi<{ total: number; tenants: TenantRow[] }>("/api/v1/platform/tenants?pageSize=100")

  const columns: Column<TenantRow>[] = [
    {
      key: "name", header: "Organization", sortValue: (r) => r.name,
      render: (r) => (
        <div className="min-w-0">
          <p className="truncate font-medium text-stone-900">{r.name}</p>
          <p className="flex items-center gap-1 text-xs text-stone-400"><Globe className="h-3 w-3" />{r.slug}.workzenhr.in</p>
        </div>
      ),
    },
    { key: "status", header: "Status", sortValue: (r) => r.status, render: (r) => <StatusBadge status={r.status} /> },
    { key: "plan", header: "Plan", hideOnMobile: true, render: (r) => (
      <div>
        <p className="text-sm font-medium">{r.plan || "-"}</p>
        {r.subscriptionStatus && <p className="text-xs text-stone-400">{r.subscriptionStatus.toLowerCase()}</p>}
      </div>
    ) },
    { key: "employees", header: "Employees", sortValue: (r) => r.employees, hideOnMobile: true, render: (r) => <span className="tabular-nums font-medium">{r.employees}</span> },
    {
      key: "ownerEmail",
      header: "Lead Contact",
      hideOnMobile: true,
      render: (r) => (
        <div className="min-w-0">
          <p className="truncate text-xs font-semibold text-stone-900">{r.ownerName}</p>
          <p className="truncate text-xs text-stone-500">{r.ownerEmail}</p>
          {r.ownerPhone ? (
            <a
              href={`tel:+91${r.ownerPhone}`}
              onClick={(e) => e.stopPropagation()}
              className="inline-flex items-center gap-1 text-[11px] font-semibold text-emerald-700 hover:underline"
            >
              +91 {r.ownerPhone}
            </a>
          ) : null}
          {r.companySize && (
            <span className="block text-[10px] text-stone-400 truncate">
              {r.companySize} · {r.industry || "General"}
            </span>
          )}
        </div>
      ),
    },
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
  const [form, setForm] = useState({ name: "", slug: "", ownerName: "", ownerEmail: "", ownerPhone: "", password: "", planCode: "PROFESSIONAL", trial: false })
  const [slugState, setSlugState] = useState<{ checking: boolean; available: boolean | null; error: string | null }>({ checking: false, available: null, error: null })
  const [showPassword, setShowPassword] = useState(false)
  const [submitting, setSubmitting] = useState(false)

  const set = (k: string, v: string | boolean) => setForm((f) => ({ ...f, [k]: v }))

  // slug availability — debounced with stale-response protection
  const slugCheckSeq = useRef(0)
  const slugCheckTimer = useRef<ReturnType<typeof setTimeout> | null>(null)
  useEffect(() => () => { if (slugCheckTimer.current) clearTimeout(slugCheckTimer.current) }, [])
  const checkSlug = (slug: string) => {
    if (slugCheckTimer.current) clearTimeout(slugCheckTimer.current)
    if (!slug) { setSlugState({ checking: false, available: null, error: null }); return }
    setSlugState({ checking: true, available: null, error: null })
    const seq = ++slugCheckSeq.current
    slugCheckTimer.current = setTimeout(async () => {
      try {
        const res = await fetch(`/api/v1/auth/slugs/${encodeURIComponent(slug)}`)
        const data = await res.json()
        if (seq !== slugCheckSeq.current) return
        setSlugState({ checking: false, available: data.available, error: data.error })
      } catch {
        if (seq !== slugCheckSeq.current) return
        setSlugState({ checking: false, available: null, error: "Check failed" })
      }
    }, 300)
  }

  const submit = async () => {
    setSubmitting(true)
    try {
      const res = await mutate<{ message: string }>("/api/v1/platform/tenants", "POST", form)
      toast.success(res.message || "Workspace provisioned")
      onOpenChange(false)
      setForm({ name: "", slug: "", ownerName: "", ownerEmail: "", ownerPhone: "", password: "", planCode: "PROFESSIONAL", trial: false })
      setShowPassword(false)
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
        <DialogBody className="grid gap-3.5 py-1">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label htmlFor="tenant-name">Organization name</Label><Input id="tenant-name" value={form.name} onChange={(e) => set("name", e.target.value)} placeholder="Acme Industries" className="border-stone-200" /></div>
            <div className="space-y-1">
              <Label htmlFor="tenant-slug">Subdomain</Label>
              <Input id="tenant-slug" value={form.slug} onChange={(e) => { const v = e.target.value.toLowerCase().replace(/[^a-z0-9-]/g, "").slice(0, 30); set("slug", v); checkSlug(v) }} placeholder="acme" className="border-stone-200" />
              <div className="min-h-[16px] text-[11px]" aria-live="polite">
                {slugState.checking ? <span className="text-stone-400">Checking...</span> : slugOk ? <span className="text-emerald-700">Available</span> : form.slug && slugState.available === false ? <span className="text-rose-600">{slugState.error}</span> : null}
              </div>
            </div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label htmlFor="tenant-owner-name">Owner name</Label><Input id="tenant-owner-name" value={form.ownerName} onChange={(e) => set("ownerName", e.target.value)} className="border-stone-200" /></div>
            <div className="space-y-1"><Label htmlFor="tenant-owner-email">Owner email</Label><Input id="tenant-owner-email" type="email" value={form.ownerEmail} onChange={(e) => set("ownerEmail", e.target.value)} className="border-stone-200" /></div>
          </div>
          <div className="space-y-1">
            <Label htmlFor="tenant-owner-phone">Contact phone (for onboarding & support)</Label>
            <div className="flex items-center">
              <span id="tenant-phone-prefix" className="flex h-9 items-center rounded-l-md border border-r-0 border-stone-200 bg-stone-50 px-2.5 text-xs font-semibold text-stone-600">
                +91
              </span>
              <Input
                id="tenant-owner-phone"
                aria-describedby="tenant-phone-prefix"
                value={form.ownerPhone}
                onChange={(e) => set("ownerPhone", e.target.value.replace(/[^0-9]/g, "").slice(0, 10))}
                placeholder="99914 88166"
                className="h-9 rounded-l-none border-stone-200"
              />
            </div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <Label htmlFor="tenant-password">Initial admin password</Label>
              <div className="relative">
                <Input id="tenant-password" type={showPassword ? "text" : "password"} autoComplete="new-password" value={form.password} onChange={(e) => set("password", e.target.value)} placeholder="min 8 characters" className="border-stone-200 pr-16" />
                <button type="button" onClick={() => setShowPassword((v) => !v)} className="absolute right-1.5 top-1/2 -translate-y-1/2 rounded px-2 py-1 text-xs font-medium text-stone-500 hover:bg-stone-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring" aria-label={showPassword ? "Hide password" : "Show password"}>{showPassword ? "Hide" : "Show"}</button>
              </div>
            </div>
            <div className="space-y-1">
              <Label htmlFor="tenant-plan">Plan</Label>
              <Select value={form.planCode} onValueChange={(v) => set("planCode", v)}>
                <SelectTrigger id="tenant-plan" className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent>{PLANS.map((p) => <SelectItem key={p} value={p}>{p.charAt(0) + p.slice(1).toLowerCase()}</SelectItem>)}</SelectContent>
              </Select>
            </div>
          </div>
          <label className="flex items-center gap-2 text-sm text-stone-600">
            <input type="checkbox" checked={form.trial} onChange={(e) => set("trial", e.target.checked)} className="h-4 w-4 rounded border-stone-300" />
            Start as trial (only for legacy/custom plans with trial days)
          </label>
        </DialogBody>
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

