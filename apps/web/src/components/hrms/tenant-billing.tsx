"use client"
// Tenant subscription & billing: current plan, module access, plan checkout
// (Razorpay or explicit mock mode) and invoice history.
import { useState } from "react"
import { toast } from "sonner"
import { BadgeCheck, Loader2, Lock, Mail, Sparkles } from "lucide-react"
import { Button } from "@/components/ui/button"
import { InvoiceHistory } from "./tenant-billing/invoice-history"
import { MockCheckoutDialog, type MockOrder } from "./tenant-billing/mock-checkout-dialog"
import { ContactBillingDialog, type ContactBillingTarget } from "./tenant-billing/contact-billing-dialog"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { useSessionStore } from "@/components/hrms/app-root"
import { PageHeader, LoadingRows, EmptyState, ErrorState, StatusBadge, ConfirmDialog } from "@/components/hrms/primitives"
import { money, fmtDate } from "@/lib/client/format"
import { exceedsOnlinePaymentLimit, MAX_ONLINE_PAYMENT_INR, MODULES } from "@/lib/plans"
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
    cancelledAt?: string | null
    plan: { id: string; code: string; name: string; description: string; priceMonthly: number; priceAnnual: number; maxEmployees: number; features: string[] }
  } | null
  seats: number
  modules: string[]
  plans: PlanRow[]
  payments: Array<{ id: string; invoiceNumber: string; amount: number; currency: string; status: string; description: string | null; paidAt: string | null; createdAt: string }>
}
interface OrderRes { ok: boolean; free?: boolean; applied?: boolean; orderId?: string; amount?: number; amountInr?: number; currency?: string; keyId?: string; seats?: number; mock?: boolean }

const inr = money

export function BillingPage() {
  const { data, loading, error, refresh } = useApi<SubData>("/api/v1/tenant/subscription")
  const [cycle, setCycle] = useState<"MONTHLY" | "ANNUAL">("MONTHLY")
  const [busyPlan, setBusyPlan] = useState<string | null>(null)
  const [mockOrder, setMockOrder] = useState<(OrderRes & MockOrder) | null>(null)
  const [confirming, setConfirming] = useState(false)
  const [cancelling, setCancelling] = useState(false)
  const [cancelOpen, setCancelOpen] = useState(false)
  const [contactTarget, setContactTarget] = useState<ContactBillingTarget | null>(null)
  const session = useSessionStore((s) => s.session)

  if (loading && !data) return <LoadingRows rows={6} />
  if (error || !data) return <ErrorState message={error || "Failed to load billing"} onRetry={refresh} />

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

  const cancelSubscription = async () => {
    setCancelling(true)
    try {
      const res = await mutate<{ message: string }>("/api/v1/tenant/subscription", "PATCH", { action: "cancel" })
      toast.success(res.message)
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Could not cancel")
    } finally {
      setCancelling(false)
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
                <StatusBadge status={sub.status} />
              </div>
              <p className="mt-1 text-sm text-stone-500">
                {sub.plan.priceMonthly === 0
                  ? "Free"
                  : sub.billingCycle === "ANNUAL"
                    ? `${inr(sub.plan.priceAnnual)}/employee/year`
                    : `${inr(sub.plan.priceMonthly)}/employee/month`} · {data.seats} billable seat{data.seats === 1 ? "" : "s"} · {sub.billingCycle === "ANNUAL" ? "annual" : "monthly"} billing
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
              <p className="text-[11px] text-stone-400">+ 18% GST at checkout</p>
              {sub.status !== "CANCELLED" && sub.plan.priceMonthly > 0 && (
                <button
                  type="button"
                  onClick={() => setCancelOpen(true)}
                  disabled={cancelling || !!sub.cancelledAt}
                  className="mt-2 text-[11px] font-medium text-stone-500 hover:text-rose-700 disabled:opacity-60"
                >
                  {cancelling ? "Cancelling…" : sub.cancelledAt ? "Cancellation scheduled" : "Cancel subscription"}
                </button>
              )}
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
                type="button"
                aria-pressed={cycle === c}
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
            const estimatedWithGst = Math.round(total * 1.18)
            const overOnlineLimit = price > 0 && exceedsOnlinePaymentLimit(estimatedWithGst)
            const requiresDirectContact = price > 0 && (cycle === "ANNUAL" || overOnlineLimit)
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
                {!current && !seatBlocked && requiresDirectContact ? (
                  <Button
                    type="button"
                    variant="outline"
                    onClick={() =>
                      setContactTarget({
                        planName: p.name,
                        cycle,
                        seats: data.seats,
                        estimatedTotalInr: estimatedWithGst,
                      })
                    }
                    className="mt-4 h-9 w-full border-amber-300 bg-amber-50 text-xs text-amber-900 hover:bg-amber-100"
                  >
                    <Mail className="mr-1.5 h-3.5 w-3.5" aria-hidden />
                    {cycle === "ANNUAL" ? "Contact for annual plan" : "Contact for billing (₹1L+)"}
                  </Button>
                ) : (
                  <Button
                    onClick={() => startCheckout(p)}
                    disabled={current || seatBlocked || busyPlan !== null}
                    className={cn("mt-4 h-9 w-full text-xs", current ? "bg-stone-100 text-stone-400" : "bg-emerald-700 text-white hover:bg-emerald-800")}
                    title={seatBlocked ? `Reduce headcount to ${p.maxEmployees} or fewer to switch to this plan` : undefined}
                  >
                    {busyPlan === p.id ? <Loader2 className="mr-1.5 h-3.5 w-3.5 animate-spin" /> : current ? null : <Sparkles className="mr-1.5 h-3.5 w-3.5" />}
                    {current ? "Current plan" : seatBlocked ? `Seat limit ${p.maxEmployees}` : price === 0 ? "Switch to Free" : sub && p.priceMonthly > sub.plan.priceMonthly ? "Upgrade" : "Switch"}
                  </Button>
                )}
              </div>
            )
          })}
        </div>
        <p className="mt-3 text-xs text-stone-400">
          Prices in INR, exclusive of 18% GST. Charges are computed server-side as plan price × active employees. Online Razorpay checkout is available for monthly plans up to {inr(MAX_ONLINE_PAYMENT_INR)} (incl. GST); annual plans and larger orders are handled via direct contact.
        </p>
      </div>

      {/* Invoices */}
      <InvoiceHistory payments={data.payments} />

      {/* Mock checkout confirmation (no Razorpay keys configured) */}
      <MockCheckoutDialog
        order={mockOrder}
        confirming={confirming}
        onCancel={() => setMockOrder(null)}
        onConfirm={confirmMock}
      />
      <ConfirmDialog
        open={cancelOpen}
        onOpenChange={(v) => { if (!cancelling) setCancelOpen(v) }}
        title="Cancel subscription?"
        description="Your paid modules stay active until the end of the current billing period, then the workspace falls back to the free plan."
        confirmLabel="Cancel subscription"
        destructive
        loading={cancelling}
        onConfirm={() => { setCancelOpen(false); void cancelSubscription() }}
      />
      <ContactBillingDialog
        key={contactTarget ? `${contactTarget.planName}-${contactTarget.cycle}` : "closed"}
        target={contactTarget}
        defaultName={session?.user?.name ?? ""}
        defaultEmail={session?.user?.email ?? ""}
        defaultOrgName={session?.tenant?.name ?? ""}
        onClose={() => setContactTarget(null)}
      />
    </div>
  )
}
