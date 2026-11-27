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
import { PageHeader, StatusBadge, DataTable, ConfirmDialog, EmptyState, ErrorState, LoadingRows, type Column } from "@/components/hrms/primitives"
import { Check, Loader2, Plus, ReceiptIndianRupee, Wallet } from "lucide-react"

// Dialogs live in ./platform-billing/; imported and re-exported to preserve import paths.
import { AssignPlanDialog } from "./platform-billing/assign-plan-dialog"
import { RecordPaymentDialog } from "./platform-billing/record-payment-dialog"
import { PlanDialog } from "./platform-billing/plan-dialog"
export { AssignPlanDialog, RecordPaymentDialog, PlanDialog }

// ---------------- subscriptions ----------------
interface SubRow {
  id: string; status: string; billingCycle: string; startedAt: string; trialEndsAt: string | null; renewsAt: string | null
  plan: { id: string; name: string; code: string; priceMonthly: number; priceAnnual: number }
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
    { key: "tenant", header: "Organization", sortValue: (r) => r.tenant.name, render: (r) => <div><p className="font-medium">{r.tenant.name}</p><p className="text-xs text-stone-400">{r.tenant.slug}.workzenhr.in</p></div> },
    { key: "plan", header: "Plan", render: (r) => <div><p className="text-sm">{r.plan.name}</p><p className="text-xs text-stone-400">{money(r.billingCycle === "ANNUAL" ? r.plan.priceAnnual : r.plan.priceMonthly)}/emp/{r.billingCycle === "ANNUAL" ? "yr" : "mo"} · {r.billingCycle.toLowerCase()}</p></div> },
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
        actions={<Button size="sm" className="bg-primary hover:bg-primary/90" onClick={() => setAssignOpen(true)}><Plus className="mr-1.5 h-4 w-4" />Assign plan</Button>}
      />
      <DataTable columns={columns} rows={data?.subscriptions || []} loading={loading} error={error} onRetry={refresh}
        searchKeys={(r) => `${r.tenant.name} ${r.plan.name} ${r.status}`} pageSize={10}
        emptyTitle="No subscriptions" />
      <AssignPlanDialog open={assignOpen} onOpenChange={setAssignOpen} onDone={refresh} />
      <ConfirmDialog open={!!confirm} onOpenChange={(v) => !v && setConfirm(null)} title={confirm?.title || ""} description={confirm?.desc} confirmLabel={confirm?.action.replace(/-/g, " ")} destructive={confirm?.destructive} loading={working} onConfirm={runAction} />
    </div>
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
        actions={<Button size="sm" className="bg-primary hover:bg-primary/90" onClick={() => setRecordOpen(true)}><Plus className="mr-1.5 h-4 w-4" />Record payment</Button>}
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

// ---------------- plans ----------------
interface PlanRow {
  id: string; code: string; name: string; description: string; priceMonthly: number; priceAnnual: number
  maxEmployees: number; trialDays: number; features: string[]; modules?: string[]; isActive: boolean; subscribers: number
}

export function PlansPage() {
  const { data, loading, error, refresh } = useApi<{ plans: PlanRow[] }>("/api/v1/platform/plans")
  const [edit, setEdit] = useState<PlanRow | null>(null)
  const [createOpen, setCreateOpen] = useState(false)
  const [deleteTarget, setDeleteTarget] = useState<PlanRow | null>(null)
  const [working, setWorking] = useState(false)

  if (loading) return <div className="space-y-4"><PageHeader title="Plans" /><LoadingRows rows={4} /></div>
  if (error || !data) return <div className="p-6"><ErrorState message={error || "Failed to load plans"} onRetry={refresh} /></div>

  return (
    <div className="space-y-5">
      <PageHeader
        title="Subscription plans"
        description="Configure plan pricing, limits and features. Changes apply to new assignments immediately."
        actions={<Button size="sm" className="bg-primary hover:bg-primary/90" onClick={() => setCreateOpen(true)}><Plus className="mr-1.5 h-4 w-4" />New plan</Button>}
      />
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {data.plans.map((p) => (
          <div key={p.id} className={`flex flex-col rounded-xl border bg-white p-5 shadow-sm ${p.isActive ? "border-stone-200" : "border-stone-200 opacity-60"}`}>
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-semibold">{p.name}</h3>
              <span className="text-xs text-stone-400">{p.subscribers} orgs</span>
            </div>
            <div className="mt-2 text-2xl font-semibold">{p.priceMonthly === 0 ? "Free" : `INR ${p.priceMonthly}`}<span className="text-xs font-normal text-stone-400">{p.priceMonthly > 0 ? "/emp/mo" : ""}</span></div>
            <p className="mt-2 line-clamp-2 text-xs text-stone-500">{p.description}</p>
            <ul className="mt-3 flex-1 space-y-1.5 text-xs text-stone-600">
              {p.features.slice(0, 4).map((f) => <li key={f} className="flex gap-1.5"><Check className="h-3.5 w-3.5 text-emerald-600" aria-hidden="true" />{f}</li>)}
              {p.features.length > 4 && <li className="text-stone-400">+{p.features.length - 4} more</li>}
            </ul>
            <div className="mt-3 flex gap-2 border-t border-stone-100 pt-3">
              <Button variant="outline" size="sm" className="h-7 flex-1 text-xs" onClick={() => setEdit(p)}>Edit</Button>
              <Button variant="outline" size="sm" className="h-8 flex-1 text-xs" onClick={() => setDeleteTarget(p)}>
                {p.isActive ? "Deactivate" : "Delete"}
              </Button>
            </div>
            {!p.isActive && <p className="mt-2 text-center text-[11px] text-stone-400">inactive</p>}
          </div>
        ))}
      </div>
      <PlanDialog key={edit?.id ?? "new"} plan={edit} open={!!edit || createOpen} onOpenChange={(v) => { if (!v) { setEdit(null); setCreateOpen(false) } }} onDone={refresh} />
      <ConfirmDialog
        open={!!deleteTarget}
        onOpenChange={(v) => !v && setDeleteTarget(null)}
        title={deleteTarget?.isActive ? "Deactivate plan?" : "Delete plan?"}
        description={deleteTarget ? `${deleteTarget.name} will no longer be available for new assignments.` : undefined}
        confirmLabel={deleteTarget?.isActive ? "Deactivate" : "Delete"}
        destructive
        loading={working}
        onConfirm={async () => {
          if (!deleteTarget) return
          setWorking(true)
          try { const res = await mutate<{ message: string }>(`/api/v1/platform/plans/${deleteTarget.id}`, "DELETE"); toast.success(res.message); setDeleteTarget(null); refresh() }
          catch (e) { toast.error(e instanceof ApiClientError ? e.message : "Failed") }
          finally { setWorking(false) }
        }}
      />
    </div>
  )
}