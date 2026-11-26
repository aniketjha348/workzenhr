"use client"
// Tenant detail page — moved from platform-tenants.tsx; re-exported by the
// original module so existing import paths keep working.
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Badge } from "@/components/ui/badge"
import { Card, CardContent } from "@/components/ui/card"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { fmtDate, fmtDateTime, money } from "@/lib/client/format"
import { PageHeader, StatusBadge, ConfirmDialog, LoadingRows, ErrorState, EmptyState } from "@/components/hrms/primitives"
import { ArrowLeft, Ban, CircleCheck, Trash2, RotateCcw, KeyRound, ExternalLink, Copy, Phone, MessageCircle, Mail } from "lucide-react"
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"

// ---------------- tenant detail ----------------
interface TenantDetail {
  tenant: {
    id: string; slug: string; name: string; status: string; ownerName: string; ownerEmail: string
    createdAt: string; provisionedAt: string; customDomain: string | null; branding: Record<string, unknown>
    leadMetadata?: Record<string, any>; deletedAt: string | null
  }
  subscription: { id: string; status: string; billingCycle: string; trialEndsAt: string | null; renewsAt: string | null; plan: { id: string; name: string; code: string; priceMonthly: number; priceAnnual: number; features: string[] } } | null
  usage: { employees: number; users: number; documents: number; attendanceRecords: number; platformEvents: number }
  users: Array<{ id: string; email: string; name: string; role: string; status: string; lastLoginAt: string | null; createdAt: string }>
  auditLogs: Array<{ id: string; actorEmail: string; action: string; createdAt: string; entityType: string | null }>
  payments: Array<{ id: string; invoiceNumber: string; amount: number; status: string; provider: string; paidAt: string | null; createdAt: string; failureReason: string | null }>
}

export function TenantDetailPage({ id, onBack }: { id: string; onBack: () => void }) {
  const { data, loading, error, refresh } = useApi<TenantDetail>(`/api/v1/platform/tenants/${id}`)
  const [confirm, setConfirm] = useState<{ action: string; title: string; description: string; destructive?: boolean; userId?: string } | null>(null)
  const [resetToken, setResetToken] = useState<string | null>(null)
  const [working, setWorking] = useState(false)

  const runAction = async () => {
    if (!confirm) return
    setWorking(true)
    try {
      // Soft-delete lives on DELETE /platform/tenants/[id]; the actions route
      // only accepts suspend/activate/restore/reset-admin.
      if (confirm.action === "delete") {
        const res = await mutate<{ message?: string }>(`/api/v1/platform/tenants/${id}`, "DELETE")
        toast.success(res.message || "Workspace deleted")
      } else {
        const res = await mutate<{ message?: string; resetToken?: string }>(`/api/v1/platform/tenants/${id}/actions`, "POST", { action: confirm.action, userId: confirm.userId })
        if (res.resetToken) {
          setResetToken(res.resetToken)
        } else {
          toast.success(res.message || "Done")
        }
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
  const lifecycleActions: Array<{ key: string; label: string; icon: typeof Ban; destructive: boolean; title: string; description: string }> = []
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
        description={`${t.slug}.workzenhr.in${t.customDomain ? ` · custom: ${t.customDomain}` : ""}`}
        breadcrumbs={["Organizations", t.slug]}
        actions={
          <div className="flex flex-wrap gap-2">
            <a href={`#/${t.slug === "acme" || t.slug === "technova" || t.slug === "northwind" ? "" : ""}`} className="hidden" aria-hidden />
            <Button variant="outline" size="sm" className="border-stone-200" onClick={() => window.open(`https://${t.slug}.workzenhr.in`, "_blank")} disabled>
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
        {/* Lead Intelligence & Upgrade Follow-up Card */}
        {t.leadMetadata && (
          <Card className="border-emerald-100 bg-gradient-to-r from-emerald-50/60 to-white shadow-none lg:col-span-3">
            <CardContent className="p-5">
              <div className="flex flex-wrap items-center justify-between gap-4">
                <div>
                  <div className="flex items-center gap-2">
                    <span className="text-[11px] font-bold uppercase tracking-wider text-emerald-800">
                      Lead Intelligence & Upgrade Follow-up
                    </span>
                    <Badge variant="outline" className="border-emerald-300 bg-emerald-100/70 text-[10px] font-semibold text-emerald-900">
                      {t.leadMetadata.leadStatus || "Free Trial Lead"}
                    </Badge>
                  </div>
                  <h4 className="mt-1 text-base font-semibold text-stone-900">
                    {t.ownerName} — {t.name}
                  </h4>
                  <p className="text-xs text-stone-500">
                    Registered on {fmtDate(t.leadMetadata.onboardingDate || t.createdAt)} • Team: {t.leadMetadata.companySize || "1-15 employees"} • Sector: {t.leadMetadata.industry || "General"}
                  </p>
                </div>

                <div className="flex flex-wrap items-center gap-2">
                  {t.leadMetadata.ownerPhone ? (
                    <a
                      href={`tel:+91${t.leadMetadata.ownerPhone}`}
                      className="inline-flex items-center gap-1.5 rounded-md border border-stone-200 bg-white px-3 py-1.5 text-xs font-semibold text-stone-700 shadow-sm hover:bg-stone-50"
                    >
                      <Phone className="h-3.5 w-3.5" aria-hidden /> Call (+91 {t.leadMetadata.ownerPhone})
                    </a>
                  ) : null}
                  {t.leadMetadata.ownerPhone ? (
                    <a
                      href={`https://wa.me/91${t.leadMetadata.ownerPhone}?text=${encodeURIComponent(`Hi ${t.ownerName}, thank you for choosing WorkZenHR for ${t.name}! How is your workspace setup going?`)}`}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="inline-flex items-center gap-1.5 rounded-md bg-emerald-700 px-3 py-1.5 text-xs font-semibold text-white shadow-sm hover:bg-emerald-800"
                    >
                      <MessageCircle className="h-3.5 w-3.5" aria-hidden /> WhatsApp lead
                    </a>
                  ) : null}
                  <a
                    href={`mailto:${t.ownerEmail}?subject=${encodeURIComponent(`Special Upgrade Offer for ${t.name} on WorkZenHR`)}`}
                    className="inline-flex items-center gap-1.5 rounded-md bg-stone-900 px-3 py-1.5 text-xs font-semibold text-white shadow-sm hover:bg-stone-800"
                  >
                    <Mail className="h-3.5 w-3.5" aria-hidden /> Email upgrade offer
                  </a>
                </div>
              </div>

              {t.leadMetadata.primaryFocus && (
                <div className="mt-3 flex items-center gap-2 rounded-md border border-stone-100 bg-white/80 p-2 text-xs text-stone-600">
                  <span className="font-semibold text-stone-800">Primary HR Need / Pain Point:</span>
                  <span>{t.leadMetadata.primaryFocus}</span>
                </div>
              )}
            </CardContent>
          </Card>
        )}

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
              <div>
                <dt className="text-xs text-stone-400">{sub?.billingCycle === "ANNUAL" ? "Annual fee" : "Monthly fee"}</dt>
                <dd className="mt-0.5 text-sm">
                  {sub ? money((sub.billingCycle === "ANNUAL" ? sub.plan.priceAnnual : sub.plan.priceMonthly) * data.usage.employees) : "—"}
                </dd>
              </div>
              <div><dt className="text-xs text-stone-400">Platform events</dt><dd className="mt-0.5 text-sm tabular-nums">{data.usage.platformEvents}</dd></div>
            </dl>
            {t.status === "DELETED" && <p className="mt-4 rounded-md bg-stone-50 px-3 py-2 text-xs text-stone-500 ring-1 ring-inset ring-stone-200">Deleted {fmtDateTime(t.deletedAt)} — restorable.</p>}
          </CardContent>
        </Card>

        <Card className="border-stone-200 shadow-none">
          <CardContent className="p-5">
            <h3 className="text-sm font-semibold">Workspace users</h3>
            <p className="mb-3 text-xs text-stone-400">Reset access generates a one-time temporary password.</p>
            <ul className="custom-scrollbar max-h-64 space-y-2 overflow-y-auto pr-1">
              {data.users.map((u) => (
                <li key={u.id} className="flex items-center justify-between gap-2 rounded-md border border-stone-100 px-3 py-2">
                  <div className="min-w-0">
                    <p className="truncate text-sm font-medium">{u.name}</p>
                    <p className="truncate text-xs text-stone-400">{u.email} · {u.role.replace(/_/g, " ")}</p>
                  </div>
                  <Button variant="outline" size="sm" className="h-8 shrink-0 text-xs" onClick={() => setConfirm({ action: "reset-admin", userId: u.id, title: `Reset access for ${u.email}?`, description: "Their sessions are terminated and a temporary password is generated.", destructive: false })}>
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
              <ul className="custom-scrollbar max-h-56 space-y-1.5 overflow-y-auto pr-1 text-sm">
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
      <Dialog open={!!resetToken} onOpenChange={(v) => { if (!v) setResetToken(null) }}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle>Access reset</DialogTitle>
            <DialogDescription>Copy this one-time token now. It will not be shown again after you close this dialog.</DialogDescription>
          </DialogHeader>
          <div className="space-y-2">
            <code className="block break-all rounded-md border border-stone-200 bg-stone-50 p-3 text-sm">{resetToken}</code>
            <Button variant="outline" size="sm" onClick={() => { if (resetToken) void navigator.clipboard.writeText(resetToken); toast.success("Token copied") }}><Copy className="mr-1.5 h-3.5 w-3.5" aria-hidden />Copy token</Button>
          </div>
          <DialogFooter><Button onClick={() => setResetToken(null)}>I have saved this token</Button></DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  )
}
