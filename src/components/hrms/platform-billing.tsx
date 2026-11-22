"use client"
// Platform admin — subscriptions & billing, plans, payments
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Switch } from "@/components/ui/switch"
import { Textarea } from "@/components/ui/textarea"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { fmtDate, fmtDateTime, money, compactMoney } from "@/lib/client/format"
import { PageHeader, StatusBadge, DataTable, ConfirmDialog, EmptyState, type Column } from "@/components/hrms/primitives"
import { Loader2, Plus, ReceiptIndianRupee, Wallet } from "lucide-react"

// ---------------- subscriptions ----------------
interface SubRow {
  id: string; status: string; billingCycle: string; startedAt: string; trialEndsAt: string | null; renewsAt: string | null
  plan: { id: string; name: string; code: string; priceMonthly: number }
  tenant: { id: string; slug: string; name: string }
}

export function SubscriptionsPage() {
  const { data, loading, error, refresh } = useApi<{ total: number; subscriptions: SubRow[] }>("/api/v1/platform/subscriptions?pageSize=100")
  const [assignOpen, setAssignOpen] = useState(false)
  const [confirm, setConfirm] = useState<{ id: string; action: string; title: string; desc: string; destructive?: boolean } | null>(null)
  const [working, setWorking] = useState(false)

  const runAction = async () => {
    if (!confirm) return
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>(`/api/v1/platform/subscriptions/${confirm.id}`, "PATCH", { action: confirm.action })
      toast.success(res.message || "Done")
      setConfirm(null)
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Action failed")
    } finally {
      setWorking(false)
    }
  }

  const columns: Column<SubRow>[] = [
    { key: "tenant", header: "Organization", sortValue: (r) => r.tenant.name, render: (r) => <div><p className="font-medium">{r.tenant.name}</p><p className="text-xs text-stone-400">{r.tenant.slug}.meridianhr.io</p></div> },
    { key: "plan", header: "Plan", render: (r) => <div><p className="text-sm">{r.plan.name}</p><p className="text-xs text-stone-400">{money(r.plan.priceMonthly)}/emp/mo · {r.billingCycle.toLowerCase()}</p></div> },
    { key: "status", header: "Status", render: (r) => <StatusBadge status={r.status} /> },
    { key: "renews", header: "Renews / Trial ends", hideOnMobile: true, render: (r) => <span className="text-xs text-stone-500">{fmtDate(r.renewsAt || r.trialEndsAt) || "—"}</span> },
    {
      key: "actions", header: "",
      render: (r) => (
        <div className="flex justify-end gap-1.5">
          {r.status !== "ACTIVE" && r.status !== "CANCELLED" && (
            <Button variant="outline" size="sm" className="h-7 text-xs" onClick={() => setConfirm({ id: r.id, action: "reactivate", title: `Reactivate ${r.tenant.name}?`, desc: "Subscription becomes active and renews from today." })}>Reactivate</Button>
          )}
          {r.status === "TRIALING" && (
            <Button variant="outline" size="sm" className="h-7 text-xs" onClick={() => setConfirm({ id: r.id, action: "extend-trial", title: "Extend trial by 14 days?", desc: "The trial end date moves forward." })}>Extend trial</Button>
          )}
          {r.status !== "CANCELLED" && (
            <Button variant="outline" size="sm" className="h-7 text-xs text-rose-600" onClick={() => setConfirm({ id: r.id, action: "cancel", title: `Cancel ${r.tenant.name}'s subscription?`, desc: "The organization keeps its data but loses paid capabilities.", destructive: true })}>Cancel</Button>
          )}
        </div>
      ),
      className: "text-right",
    },
  ]

  return (
    <div className="space-y-5">
      <PageHeader
        title="Subscriptions & billing"
        description="Plan assignments, trials, renewals and cancellations across tenants."
        actions={<Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => setAssignOpen(true)}><Plus className="mr-1.5 h-4 w-4" />Assign plan</Button>}
      />
      <DataTable columns={columns} rows={data?.subscriptions || []} loading={loading} error={error} onRetry={refresh}
        searchKeys={(r) => `${r.tenant.name} ${r.plan.name} ${r.status}`} pageSize={10}
        emptyTitle="No subscriptions" />
      <AssignPlanDialog open={assignOpen} onOpenChange={setAssignOpen} onDone={refresh} />
      <ConfirmDialog open={!!confirm} onOpenChange={(v) => !v && setConfirm(null)} title={confirm?.title || ""} description={confirm?.desc} confirmLabel={confirm?.action.replace(/-/g, " ")} destructive={confirm?.destructive} loading={working} onConfirm={runAction} />
    </div>
  )
}

function AssignPlanDialog({ open, onOpenChange, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const { data } = useApi<{ tenants: Array<{ id: string; name: string; slug: string; status: string }> }>("/api/v1/platform/tenants?pageSize=100", [open])
  const { data: plans } = useApi<{ plans: Array<{ id: string; code: string; name: string; isActive: boolean; trialDays: number }> }>(open ? "/api/v1/platform/plans" : null, [open])
  const [form, setForm] = useState({ tenantId: "", planId: "", billingCycle: "MONTHLY", trial: false })
  const [working, setWorking] = useState(false)

  const submit = async () => {
    setWorking(true)
    try {
      const res = await mutate<{ message: string }>("/api/v1/platform/subscriptions", "POST", form)
      toast.success(res.message)
      onOpenChange(false)
      onDone()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed to assign plan")
    } finally {
      setWorking(false)
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader><DialogTitle>Assign plan to organization</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="space-y-1">
            <Label>Organization</Label>
            <Select value={form.tenantId} onValueChange={(v) => setForm((f) => ({ ...f, tenantId: v }))}>
              <SelectTrigger className="border-stone-200"><SelectValue placeholder="Select organization" /></SelectTrigger>
              <SelectContent className="max-h-60">
                {(data?.tenants || []).filter((t) => t.status !== "DELETED").map((t) => <SelectItem key={t.id} value={t.id}>{t.name} ({t.slug})</SelectItem>)}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1">
            <Label>Plan</Label>
            <Select value={form.planId} onValueChange={(v) => setForm((f) => ({ ...f, planId: v }))}>
              <SelectTrigger className="border-stone-200"><SelectValue placeholder="Select plan" /></SelectTrigger>
              <SelectContent>{(plans?.plans || []).filter((p) => p.isActive).map((p) => <SelectItem key={p.id} value={p.id}>{p.name}</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="space-y-1">
            <Label>Billing cycle</Label>
            <Select value={form.billingCycle} onValueChange={(v) => setForm((f) => ({ ...f, billingCycle: v }))}>
              <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
              <SelectContent><SelectItem value="MONTHLY">Monthly</SelectItem><SelectItem value="ANNUAL">Annual</SelectItem></SelectContent>
            </Select>
          </div>
          <label className="flex items-center justify-between rounded-md border border-stone-200 px-3 py-2 text-sm">
            <span>Start as trial <span className="text-xs text-stone-400">(if plan supports)</span></span>
            <Switch checked={form.trial} onCheckedChange={(v) => setForm((f) => ({ ...f, trial: v }))} />
          </label>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.tenantId || !form.planId} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Assign</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

// ---------------- payments ----------------
interface PaymentRow {
  id: string; invoiceNumber: string; amount: number; currency: string; status: string; provider: string
  reference: string | null; description: string | null; failureReason: string | null; paidAt: string | null; createdAt: string
  tenant: { id: string; slug: string; name: string }
}

export function PaymentsPage() {
  const { data, loading, error, refresh } = useApi<{ total: number; payments: PaymentRow[] }>("/api/v1/platform/payments?pageSize=100")
  const [recordOpen, setRecordOpen] = useState(false)

  const columns: Column<PaymentRow>[] = [
    { key: "invoice", header: "Invoice", render: (r) => <p className="font-medium">{r.invoiceNumber}</p> },
    { key: "tenant", header: "Organization", sortValue: (r) => r.tenant.name, render: (r) => r.tenant.name },
    { key: "amount", header: "Amount", sortValue: (r) => r.amount, render: (r) => <span className="font-medium tabular-nums">{money(r.amount)}</span> },
    { key: "status", header: "Status", render: (r) => <StatusBadge status={r.status} /> },
    { key: "provider", header: "Provider", hideOnMobile: true, render: (r) => <span className="text-sm text-stone-600">{r.provider}</span> },
    { key: "date", header: "Date", sortValue: (r) => r.createdAt, hideOnMobile: true, render: (r) => <span className="text-xs text-stone-500">{fmtDate(r.paidAt || r.createdAt)}</span> },
    { key: "detail", header: "", hideOnMobile: true, render: (r) => r.failureReason ? <span className="text-xs text-rose-600">{r.failureReason}</span> : <span className="text-xs text-stone-400">{r.description}</span> },
  ]

  const total = (data?.payments || []).filter((p) => p.status === "PAID").reduce((s, p) => s + p.amount, 0)
  const failed = (data?.payments || []).filter((p) => p.status === "FAILED").length

  return (
    <div className="space-y-5">
      <PageHeader
        title="Payments"
        description="Invoice history and failed payment tracking. Payment-provider abstraction keeps Razorpay integration configurable."
        actions={<Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => setRecordOpen(true)}><Plus className="mr-1.5 h-4 w-4" />Record payment</Button>}
      />
      <div className="grid grid-cols-2 gap-4 sm:grid-cols-3">
        <div className="rounded-lg border border-stone-200 bg-white p-4"><p className="text-xs text-stone-400">Collected (visible)</p><p className="mt-1 text-2xl font-semibold tabular-nums">{compactMoney(total)}</p></div>
        <div className="rounded-lg border border-stone-200 bg-white p-4"><p className="text-xs text-stone-400">Invoices</p><p className="mt-1 text-2xl font-semibold tabular-nums">{data?.total ?? "—"}</p></div>
        <div className="rounded-lg border border-stone-200 bg-white p-4"><p className="text-xs text-stone-400">Failed payments</p><p className="mt-1 text-2xl font-semibold tabular-nums text-rose-600">{failed}</p></div>
      </div>
      <DataTable columns={columns} rows={data?.payments || []} loading={loading} error={error} onRetry={refresh}
        searchKeys={(r) => `${r.invoiceNumber} ${r.tenant.name} ${r.status}`} pageSize={12} emptyTitle="No payments recorded" />
      <RecordPaymentDialog open={recordOpen} onOpenChange={setRecordOpen} onDone={refresh} />
    </div>
  )
}

function RecordPaymentDialog({ open, onOpenChange, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const { data } = useApi<{ tenants: Array<{ id: string; name: string; slug: string }> }>("/api/v1/platform/tenants?pageSize=100", [open])
  const [form, setForm] = useState({ tenantId: "", amount: "", status: "PAID", provider: "MANUAL", reference: "", description: "" })
  const [working, setWorking] = useState(false)

  const submit = async () => {
    setWorking(true)
    try {
      await mutate("/api/v1/platform/payments", "POST", { ...form, amount: parseInt(form.amount) || 0, reference: form.reference || undefined, description: form.description || undefined })
      toast.success("Payment recorded")
      onOpenChange(false)
      setForm({ tenantId: "", amount: "", status: "PAID", provider: "MANUAL", reference: "", description: "" })
      onDone()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed to record")
    } finally {
      setWorking(false)
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader><DialogTitle>Record a payment</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="space-y-1">
            <Label>Organization</Label>
            <Select value={form.tenantId} onValueChange={(v) => setForm((f) => ({ ...f, tenantId: v }))}>
              <SelectTrigger className="border-stone-200"><SelectValue placeholder="Select organization" /></SelectTrigger>
              <SelectContent className="max-h-60">{(data?.tenants || []).filter((t) => t.status !== "DELETED").map((t) => <SelectItem key={t.id} value={t.id}>{t.name}</SelectItem>)}</SelectContent>
            </Select>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>Amount (₹)</Label><Input type="number" value={form.amount} onChange={(e) => setForm((f) => ({ ...f, amount: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1">
              <Label>Status</Label>
              <Select value={form.status} onValueChange={(v) => setForm((f) => ({ ...f, status: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent><SelectItem value="PAID">Paid</SelectItem><SelectItem value="FAILED">Failed</SelectItem></SelectContent>
              </Select>
            </div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <Label>Provider</Label>
              <Select value={form.provider} onValueChange={(v) => setForm((f) => ({ ...f, provider: v }))}>
                <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent><SelectItem value="MANUAL">Manual</SelectItem><SelectItem value="RAZORPAY">Razorpay</SelectItem></SelectContent>
              </Select>
            </div>
            <div className="space-y-1"><Label>Reference</Label><Input value={form.reference} onChange={(e) => setForm((f) => ({ ...f, reference: e.target.value }))} placeholder="pay_xxx" className="border-stone-200" /></div>
          </div>
          <div className="space-y-1"><Label>Description</Label><Input value={form.description} onChange={(e) => setForm((f) => ({ ...f, description: e.target.value }))} className="border-stone-200" /></div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.tenantId || !form.amount} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Record</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}

// ---------------- plans ----------------
interface PlanRow {
  id: string; code: string; name: string; description: string; priceMonthly: number; priceAnnual: number
  maxEmployees: number; trialDays: number; features: string[]; isActive: boolean; subscribers: number
}

export function PlansPage() {
  const { data, loading, error, refresh } = useApi<{ plans: PlanRow[] }>("/api/v1/platform/plans")
  const [edit, setEdit] = useState<PlanRow | null>(null)
  const [createOpen, setCreateOpen] = useState(false)

  if (loading) return <div className="space-y-4"><PageHeader title="Plans" /><EmptyState title="Loading…" /></div>
  if (error || !data) return <div className="p-6"><EmptyState title={error || "Failed to load plans"} /></div>

  return (
    <div className="space-y-5">
      <PageHeader
        title="Subscription plans"
        description="Configure plan pricing, limits and features. Changes apply to new assignments immediately."
        actions={<Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => setCreateOpen(true)}><Plus className="mr-1.5 h-4 w-4" />New plan</Button>}
      />
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {data.plans.map((p) => (
          <div key={p.id} className={`flex flex-col rounded-xl border bg-white p-5 shadow-sm ${p.isActive ? "border-stone-200" : "border-stone-200 opacity-60"}`}>
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-semibold">{p.name}</h3>
              <span className="text-xs text-stone-400">{p.subscribers} orgs</span>
            </div>
            <div className="mt-2 text-2xl font-semibold">{p.priceMonthly === 0 ? "Free" : `₹${p.priceMonthly}`}<span className="text-xs font-normal text-stone-400">{p.priceMonthly > 0 ? "/emp/mo" : ""}</span></div>
            <p className="mt-2 line-clamp-2 text-xs text-stone-500">{p.description}</p>
            <ul className="mt-3 flex-1 space-y-1.5 text-xs text-stone-600">
              {p.features.slice(0, 4).map((f) => <li key={f} className="flex gap-1.5"><span className="text-emerald-600">✓</span>{f}</li>)}
              {p.features.length > 4 && <li className="text-stone-400">+{p.features.length - 4} more</li>}
            </ul>
            <div className="mt-3 flex gap-2 border-t border-stone-100 pt-3">
              <Button variant="outline" size="sm" className="h-7 flex-1 text-xs" onClick={() => setEdit(p)}>Edit</Button>
              <Button
                variant="outline" size="sm" className="h-7 flex-1 text-xs"
                onClick={async () => {
                  try {
                    const res = await mutate<{ message: string }>(`/api/v1/platform/plans/${p.id}`, "DELETE")
                    toast.success(res.message)
                    refresh()
                  } catch (e) { toast.error(e instanceof ApiClientError ? e.message : "Failed") }
                }}
              >
                {p.isActive ? "Deactivate" : "Delete"}
              </Button>
            </div>
            {!p.isActive && <p className="mt-2 text-center text-[11px] text-stone-400">inactive</p>}
          </div>
        ))}
      </div>
      <PlanDialog plan={edit} open={!!edit || createOpen} onOpenChange={(v) => { if (!v) { setEdit(null); setCreateOpen(false) } }} onDone={refresh} />
    </div>
  )
}

function PlanDialog({ plan, open, onOpenChange, onDone }: { plan: PlanRow | null; open: boolean; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [form, setForm] = useState(() => ({
    code: plan?.code || "", name: plan?.name || "", description: plan?.description || "",
    priceMonthly: plan?.priceMonthly ?? 0, priceAnnual: plan?.priceAnnual ?? 0,
    maxEmployees: plan?.maxEmployees ?? 0, trialDays: plan?.trialDays ?? 14,
    features: (plan?.features || []).join("\n"),
  }))
  const [working, setWorking] = useState(false)
  // reinit when opening for a different plan
  const [lastPlanId, setLastPlanId] = useState<string | null>(null)
  if (open && plan && plan.id !== lastPlanId) {
    setLastPlanId(plan.id)
    setForm({ code: plan.code, name: plan.name, description: plan.description, priceMonthly: plan.priceMonthly, priceAnnual: plan.priceAnnual, maxEmployees: plan.maxEmployees, trialDays: plan.trialDays, features: plan.features.join("\n") })
  }

  const submit = async () => {
    setWorking(true)
    try {
      const payload = { ...form, features: form.features.split("\n").map((s) => s.trim()).filter(Boolean), maxEmployees: Number(form.maxEmployees), trialDays: Number(form.trialDays), priceMonthly: Number(form.priceMonthly), priceAnnual: Number(form.priceAnnual) }
      if (plan) {
        await mutate(`/api/v1/platform/plans/${plan.id}`, "PATCH", payload)
        toast.success("Plan updated")
      } else {
        await mutate("/api/v1/platform/plans", "POST", payload)
        toast.success("Plan created")
      }
      onOpenChange(false)
      onDone()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setWorking(false)
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader><DialogTitle>{plan ? `Edit plan — ${plan.name}` : "Create plan"}</DialogTitle></DialogHeader>
        <div className="grid gap-3.5 py-1">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>Code</Label><Input value={form.code} disabled={!!plan} onChange={(e) => setForm((f) => ({ ...f, code: e.target.value.toUpperCase() }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label>Name</Label><Input value={form.name} onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="space-y-1"><Label>Description</Label><Input value={form.description} onChange={(e) => setForm((f) => ({ ...f, description: e.target.value }))} className="border-stone-200" /></div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>₹ / employee / month</Label><Input type="number" value={form.priceMonthly} onChange={(e) => setForm((f) => ({ ...f, priceMonthly: +e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label>₹ / employee / year</Label><Input type="number" value={form.priceAnnual} onChange={(e) => setForm((f) => ({ ...f, priceAnnual: +e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label>Max employees (0 = ∞)</Label><Input type="number" value={form.maxEmployees} onChange={(e) => setForm((f) => ({ ...f, maxEmployees: +e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label>Trial days</Label><Input type="number" value={form.trialDays} onChange={(e) => setForm((f) => ({ ...f, trialDays: +e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="space-y-1"><Label>Features (one per line)</Label><Textarea rows={5} value={form.features} onChange={(e) => setForm((f) => ({ ...f, features: e.target.value }))} className="border-stone-200" /></div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.code || !form.name} className="bg-emerald-700 hover:bg-emerald-800">{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Save</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
