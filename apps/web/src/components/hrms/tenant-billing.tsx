"use client"
// Tenant subscription & billing: current plan, module access, plan checkout
// (Razorpay or explicit mock mode) and invoice history.
import { useState } from "react"
import { toast } from "sonner"
import { BadgeCheck, CreditCard, Loader2, Lock, Receipt, Sparkles } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { useSessionStore } from "@/components/hrms/app-root"
import { PageHeader, LoadingRows, EmptyState } from "@/components/hrms/primitives"
import { MODULES } from "@/lib/plans"
import { loadRazorpay } from "@/lib/client/razorpay"
import { cn } from "@/lib/utils"

interface PlanRow {
  id: string; code: string; name: string; description: string
  priceMonthly: number; priceAnnual: number; maxEmployees: number
  features: string[]; modules: string[]
}
interface SubData {
  subscription: {
    id: string; status: string; billingCycle: string; renewsAt: string | null; trialEndsAt: string | null
    plan: { id: string; code: string; name: string; description: string; priceMonthly: number; priceAnnual: number; maxEmployees: number; features: string[] }
  } | null
  seats: number
  modules: string[]
  plans: PlanRow[]
  payments: Array<{ id: string; invoiceNumber: string; amount: number; currency: string; status: string; description: string | null; paidAt: string | null; createdAt: string }>
}
interface OrderRes { ok: boolean; free?: boolean; applied?: boolean; orderId?: string; amount?: number; amountInr?: number; currency?: string; keyId?: string; seats?: number; mock?: boolean }

const inr = (n: number) => `₹${n.toLocaleString("en-IN")}`
const fmtDate = (s: string | null) => (s ? new Date(s).toLocaleDateString("en-IN", { day: "numeric", month: "short", year: "numeric" }) : "—")

export function BillingPage() {
  const { data, loading, error, refresh } = useApi<SubData>("/api/v1/tenant/subscription")
  const [cycle, setCycle] = useState<"MONTHLY" | "ANNUAL">("MONTHLY")
  const [busyPlan, setBusyPlan] = useState<string | null>(null)
  const [mockOrder, setMockOrder] = useState<(OrderRes & { planName: string }) | null>(null)
  const [confirming, setConfirming] = useState(false)

  if (loading && !data) return <LoadingRows rows={6} />
  if (error || !data) return <div className="p-6"><EmptyState title={error || "Failed to load billing"} /></div>

  const sub = data.subscription
  const currentCode = sub?.plan.code

  const afterPlanChange = async (message: string) => {
    toast.success(message)
    refresh()
    await useSessionStore.getState().load() // re-gates nav/modules immediately
  }

  const verify = async (orderId: string, paymentId: string, signature: string) => {
    await mutate("/api/v1/tenant/payments/verify", "POST", { orderId, paymentId, signature })
    await afterPlanChange("Payment verified — your plan is active.")
  }

  const startCheckout = async (plan: PlanRow) => {
    setBusyPlan(plan.id)
    try {
      const order = await mutate<OrderRes>("/api/v1/tenant/payments/order", "POST", { planId: plan.id, billingCycle: cycle })
      if (order.free) {
        await afterPlanChange(`Switched to ${plan.name}.`)
        return
      }
      if (order.mock) {
        setMockOrder({ ...order, planName: plan.name })
        return
      }
      const Razorpay = await loadRazorpay()
      const rz = new Razorpay({
        key: order.keyId,
        amount: order.amount,
        currency: order.currency || "INR",
        name: "WorkZenHR",
        description: `${plan.name} — ${order.seats} seat(s), ${cycle === "ANNUAL" ? "annual" : "monthly"}`,
        order_id: order.orderId,
        theme: { color: "#047857" },
        handler: (resp: { razorpay_order_id: string; razorpay_payment_id: string; razorpay_signature: string }) => {
          verify(resp.razorpay_order_id, resp.razorpay_payment_id, resp.razorpay_signature).catch((e) =>
            toast.error(e instanceof ApiClientError ? e.message : "Payment verification failed"),
          )
        },
        modal: { ondismiss: () => toast.info("Checkout closed — no charge was made.") },
      })
      rz.open()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Could not start checkout")
    } finally {
      setBusyPlan(null)
    }
  }

  const confirmMock = async () => {
    if (!mockOrder?.orderId) return
    setConfirming(true)
    try {
      await verify(mockOrder.orderId, `pay_mock_${Date.now()}`, "mock_signature")
      setMockOrder(null)
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Verification failed")
    } finally {
      setConfirming(false)
    }
  }

  const statusTone =
    sub?.status === "ACTIVE" ? "bg-emerald-50 text-emerald-700 ring-emerald-200"
    : sub?.status === "TRIALING" ? "bg-amber-50 text-amber-700 ring-amber-200"
    : "bg-rose-50 text-rose-700 ring-rose-200"

  return (
    <div className="space-y-6">
      <PageHeader title="Subscription & Billing" description="Your plan, module access, checkout and invoices." breadcrumbs={["Admin", "Billing"]} />

      {/* Current plan */}
      {sub ? (
        <div className="rounded-lg border border-stone-200 bg-white p-5">
          <div className="flex flex-wrap items-start justify-between gap-3">
            <div>
              <div className="flex items-center gap-2">
                <h2 className="text-base font-semibold text-stone-900">{sub.plan.name}</h2>
                <span className={cn("rounded-full px-2 py-0.5 text-[11px] font-semibold ring-1 ring-inset", statusTone)}>{sub.status}</span>
              </div>
              <p className="mt-1 text-sm text-stone-500">
                {sub.plan.priceMonthly === 0 ? "Free" : `${inr(sub.plan.priceMonthly)}/employee/month`} · {data.seats} billable seat{data.seats === 1 ? "" : "s"} · {sub.billingCycle === "ANNUAL" ? "annual" : "monthly"} billing
              </p>
              <p className="mt-1 text-xs text-stone-400">
                {sub.status === "TRIALING" ? `Trial ends ${fmtDate(sub.trialEndsAt)}` : sub.renewsAt ? `Renews ${fmtDate(sub.renewsAt)}` : "No renewal scheduled"}
              </p>
            </div>
            <div className="text-right text-sm">
              <p className="text-xs text-stone-400">Estimated {cycle === "ANNUAL" ? "annual" : "monthly"} total</p>
              <p className="text-lg font-bold text-stone-900">
                {inr((cycle === "ANNUAL" ? sub.plan.priceAnnual : sub.plan.priceMonthly) * data.seats)}
              </p>
            </div>
          </div>
          <div className="mt-4 flex flex-wrap gap-1.5 border-t border-stone-100 pt-4">
            {MODULES.map((m) => {
              const included = data.modules.includes(m.key)
              return (
                <span
                  key={m.key}
                  className={cn(
                    "inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-[11px] font-medium ring-1 ring-inset",
                    included ? "bg-emerald-50 text-emerald-700 ring-emerald-200" : "bg-stone-50 text-stone-400 ring-stone-200",
                  )}
                  title={included ? "Included in your plan" : "Not in your plan — upgrade to enable"}
                >
                  {included ? <BadgeCheck className="h-3 w-3" aria-hidden /> : <Lock className="h-3 w-3" aria-hidden />}
                  {m.name}
                </span>
              )
            })}
          </div>
        </div>
      ) : (
        <EmptyState title="No subscription found" description="Contact support to attach a plan to this workspace." />
      )}

      {/* Plan chooser */}
      <div>
        <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-sm font-semibold text-stone-900">Change plan</h3>
          <div className="flex items-center gap-1 rounded-md border border-stone-200 p-0.5 text-xs">
            {(["MONTHLY", "ANNUAL"] as const).map((c) => (
              <button
                key={c}
                onClick={() => setCycle(c)}
                className={cn("rounded px-2.5 py-1 font-medium transition-colors", cycle === c ? "bg-emerald-700 text-white" : "text-stone-500 hover:text-stone-800")}
              >
                {c === "MONTHLY" ? "Monthly" : "Annual (2 months free)"}
              </button>
            ))}
          </div>
        </div>
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
          {data.plans.map((p) => {
            const current = p.code === currentCode
            const price = cycle === "ANNUAL" ? p.priceAnnual : p.priceMonthly
            const total = price * data.seats
            const seatBlocked = p.maxEmployees > 0 && data.seats > p.maxEmployees
            return (
              <div key={p.id} className={cn("flex flex-col rounded-lg border bg-white p-4", current ? "border-emerald-600 ring-1 ring-emerald-600" : "border-stone-200")}>
                <div className="flex items-center justify-between">
                  <h4 className="text-sm font-semibold text-stone-900">{p.name}</h4>
                  {current && <span className="rounded-full bg-emerald-50 px-2 py-0.5 text-[10px] font-semibold text-emerald-700 ring-1 ring-inset ring-emerald-200">Current</span>}
                </div>
                <p className="mt-1 min-h-[32px] text-xs text-stone-500">{p.description}</p>
                <p className="mt-2 text-xl font-bold text-stone-900">
                  {price === 0 ? "Free" : inr(price)}
                  {price > 0 && <span className="text-xs font-normal text-stone-400">/emp/{cycle === "ANNUAL" ? "yr" : "mo"}</span>}
                </p>
                <p className="mt-0.5 text-[11px] text-stone-400">
                  {p.maxEmployees > 0 ? `Up to ${p.maxEmployees} employees` : "Unlimited employees"}
                  {price > 0 && <> · {inr(total)} total</>}
                </p>
                <ul className="mt-3 flex-1 space-y-1.5 border-t border-stone-100 pt-3">
                  {p.features.slice(0, 6).map((f) => (
                    <li key={f} className="flex items-start gap-1.5 text-[11px] text-stone-600">
                      <BadgeCheck className="mt-0.5 h-3 w-3 shrink-0 text-emerald-600" aria-hidden />{f}
                    </li>
                  ))}
                </ul>
                <Button
                  onClick={() => startCheckout(p)}
                  disabled={current || seatBlocked || busyPlan !== null}
                  className={cn("mt-4 h-9 w-full text-xs", current ? "bg-stone-100 text-stone-400" : "bg-emerald-700 text-white hover:bg-emerald-800")}
                  title={seatBlocked ? `Reduce headcount to ${p.maxEmployees} or fewer to switch to this plan` : undefined}
                >
                  {busyPlan === p.id ? <Loader2 className="mr-1.5 h-3.5 w-3.5 animate-spin" /> : current ? null : <Sparkles className="mr-1.5 h-3.5 w-3.5" />}
                  {current ? "Current plan" : seatBlocked ? `Seat limit ${p.maxEmployees}` : price === 0 ? "Switch to Free" : sub && p.priceMonthly > sub.plan.priceMonthly ? "Upgrade" : "Switch"}
                </Button>
              </div>
            )
          })}
        </div>
        <p className="mt-3 text-xs text-stone-400">Prices in INR, exclusive of 18% GST. Charges are computed server-side as plan price × active employees.</p>
      </div>

      {/* Invoices */}
      <div className="rounded-lg border border-stone-200 bg-white">
        <div className="flex items-center gap-2 border-b border-stone-100 px-4 py-3">
          <Receipt className="h-4 w-4 text-stone-400" aria-hidden />
          <h3 className="text-sm font-semibold text-stone-900">Invoice history</h3>
        </div>
        {data.payments.length === 0 ? (
          <p className="px-4 py-8 text-center text-sm text-stone-400">No payments yet.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead>
                <tr className="border-b border-stone-100 text-xs text-stone-400">
                  <th className="px-4 py-2 font-medium">Invoice</th>
                  <th className="px-4 py-2 font-medium">Date</th>
                  <th className="px-4 py-2 font-medium">Description</th>
                  <th className="px-4 py-2 text-right font-medium">Amount</th>
                  <th className="px-4 py-2 font-medium">Status</th>
                </tr>
              </thead>
              <tbody>
                {data.payments.map((p) => (
                  <tr key={p.id} className="border-b border-stone-50 last:border-0">
                    <td className="px-4 py-2.5 font-mono text-xs text-stone-700">{p.invoiceNumber}</td>
                    <td className="px-4 py-2.5 text-xs text-stone-500">{fmtDate(p.paidAt || p.createdAt)}</td>
                    <td className="max-w-[280px] truncate px-4 py-2.5 text-xs text-stone-500" title={p.description || ""}>{p.description || "—"}</td>
                    <td className="px-4 py-2.5 text-right text-xs font-semibold text-stone-800">{inr(p.amount)}</td>
                    <td className="px-4 py-2.5"><span className="rounded-full bg-emerald-50 px-2 py-0.5 text-[10px] font-semibold text-emerald-700 ring-1 ring-inset ring-emerald-200">{p.status}</span></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Mock checkout confirmation (no Razorpay keys configured) */}
      <Dialog open={mockOrder !== null} onOpenChange={(o) => !o && setMockOrder(null)}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle className="flex items-center gap-2 text-base"><CreditCard className="h-4 w-4 text-emerald-700" /> Simulated checkout</DialogTitle>
            <DialogDescription className="text-xs text-stone-500">
              Razorpay keys are not configured, so this environment runs in explicit mock mode. No real money moves.
            </DialogDescription>
          </DialogHeader>
          <div className="rounded-md bg-stone-50 p-3 text-sm text-stone-700 ring-1 ring-inset ring-stone-200">
            <p><strong>{mockOrder?.planName}</strong> — {mockOrder?.seats} seat(s)</p>
            <p className="mt-1 text-lg font-bold">{inr(mockOrder?.amountInr ?? Math.round((mockOrder?.amount || 0) / 100))}</p>
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setMockOrder(null)}>Cancel</Button>
            <Button onClick={confirmMock} disabled={confirming} className="bg-emerald-700 text-white hover:bg-emerald-800">
              {confirming ? <Loader2 className="mr-1.5 h-4 w-4 animate-spin" /> : null}Confirm simulated payment
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  )
}
