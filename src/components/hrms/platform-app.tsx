"use client"
// Platform administration surface — SaaS owner control panel.
// Admin pages are lazy chunks: the console boots with shell + dashboard only,
// and each administration module streams in on first visit.
import { useEffect, useMemo, useState } from "react"
import { toast } from "sonner"
import dynamic from "next/dynamic"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { useSessionStore } from "@/components/hrms/app-root"
import { Spinner } from "@/components/hrms/spinner"
import { useApi, mutate } from "@/lib/client/api"
import { compactMoney, fmtDateTime, money } from "@/lib/client/format"
import { PageHeader, StatCard, StatusBadge, DataTable, EmptyState, ErrorState, LoadingRows, ConfirmDialog, type Column } from "@/components/hrms/primitives"
import { LogoMark } from "@/components/hrms/logo"
import {
  LayoutDashboard, Building2, CreditCard, ReceiptIndianRupee, Layers, UsersRound, ScrollText, Settings, Activity,
  Menu, X, LogOut, Plus,
} from "lucide-react"
import { cn } from "@/lib/utils"
import { ADMIN_HOST, hostUrl, hostSubPath } from "@/lib/host"
import { Bar, BarChart, CartesianGrid, LabelList, ResponsiveContainer, Tooltip as ChartTooltip, XAxis, YAxis } from "recharts"

// Skeleton shown while a lazily-loaded admin page chunk streams in.
function PageChunk() {
  return (
    <div className="space-y-4">
      <Skeleton className="h-7 w-56" />
      <div className="grid grid-cols-2 gap-4 md:grid-cols-4">
        {[0, 1, 2, 3].map((i) => <Skeleton key={i} className="h-24" />)}
      </div>
      <Skeleton className="h-72 w-full" />
    </div>
  )
}

const TenantListPage = dynamic(() => import("@/components/hrms/platform-tenants").then((m) => m.TenantListPage), { ssr: false, loading: PageChunk })
const TenantDetailPage = dynamic(() => import("@/components/hrms/platform-tenants").then((m) => m.TenantDetailPage), { ssr: false, loading: PageChunk })
const SubscriptionsPage = dynamic(() => import("@/components/hrms/platform-billing").then((m) => m.SubscriptionsPage), { ssr: false, loading: PageChunk })
const PlansPage = dynamic(() => import("@/components/hrms/platform-billing").then((m) => m.PlansPage), { ssr: false, loading: PageChunk })
const PaymentsPage = dynamic(() => import("@/components/hrms/platform-billing").then((m) => m.PaymentsPage), { ssr: false, loading: PageChunk })
const PlatformUsersPage = dynamic(() => import("@/components/hrms/platform-admin").then((m) => m.PlatformUsersPage), { ssr: false, loading: PageChunk })
const AuditLogsPage = dynamic(() => import("@/components/hrms/platform-admin").then((m) => m.AuditLogsPage), { ssr: false, loading: PageChunk })
const PlatformSettingsPage = dynamic(() => import("@/components/hrms/platform-admin").then((m) => m.PlatformSettingsPage), { ssr: false, loading: PageChunk })
const MonitoringPage = dynamic(() => import("@/components/hrms/platform-admin").then((m) => m.MonitoringPage), { ssr: false, loading: PageChunk })

// Grouped nav — Dashboard / Customers / Billing / Platform — keeps 9 routes scannable.
const NAV_GROUPS = [
  { label: null, items: [{ key: "dashboard", label: "Dashboard", icon: LayoutDashboard }] },
  { label: "Customers", items: [{ key: "tenants", label: "Organizations", icon: Building2 }] },
  {
    label: "Billing",
    items: [
      { key: "subscriptions", label: "Subscriptions & Billing", icon: CreditCard },
      { key: "payments", label: "Payments", icon: ReceiptIndianRupee },
      { key: "plans", label: "Plans", icon: Layers },
    ],
  },
  {
    label: "Platform",
    items: [
      { key: "users", label: "Platform Users", icon: UsersRound },
      { key: "audit", label: "Audit Logs", icon: ScrollText },
      { key: "settings", label: "Settings", icon: Settings },
      { key: "monitoring", label: "Monitoring", icon: Activity },
    ],
  },
]

type AdminRoute = string // "dashboard" | "tenants" | "tenants/<id>" | ...

export default function PlatformApp({ navigate }: { navigate: (to: string) => void }) {
  const { session, logout } = useSessionStore()
  const rawRoute = typeof window !== "undefined" ? hostSubPath(window.location.hash, ADMIN_HOST, "dashboard") : "dashboard"
  const [subRoute, setSubRoute] = useState<AdminRoute>(rawRoute || "dashboard")
  const [sidebarOpen, setSidebarOpen] = useState(false)

  useEffect(() => {
    const onHash = () => {
      setSubRoute(hostSubPath(window.location.hash, ADMIN_HOST, "dashboard"))
    }
    window.addEventListener("hashchange", onHash)
    return () => window.removeEventListener("hashchange", onHash)
  }, [])

  const go = (r: string) => {
    window.location.assign(r === "dashboard" ? `#${ADMIN_HOST}` : `#${ADMIN_HOST}/${r}`)
    setSubRoute(r)
    setSidebarOpen(false)
  }

  const [pageKey, ...rest] = subRoute.split("/")
  const detailId = rest.join("/")

  return (
    <div className="min-h-screen bg-stone-50 text-stone-900">
      {/* topbar */}
      <header className="sticky top-0 z-30 border-b border-stone-200 bg-white">
        <div className="flex h-14 items-center justify-between px-4 lg:px-6">
          <div className="flex items-center gap-3">
            <button className="flex h-11 w-11 items-center justify-center rounded-md transition-colors hover:bg-stone-100 lg:hidden" onClick={() => setSidebarOpen((v) => !v)} aria-label="Toggle navigation">
              {sidebarOpen ? <X className="h-5 w-5" /> : <Menu className="h-5 w-5" />}
            </button>
            <div className="flex items-center gap-2.5">
              <span className="flex h-7 w-7 items-center justify-center rounded-[7px] bg-emerald-700 text-white">
                <LogoMark className="h-[18px] w-[18px]" />
              </span>
              <div className="leading-tight">
                <p className="text-sm font-semibold tracking-tight">WorkZenHR <span className="font-normal text-stone-500">Platform</span></p>
                <p className="text-[11px] text-stone-500">admin.workzenhr.in</p>
              </div>
            </div>
          </div>
          <div className="flex items-center gap-2">
            <Button variant="outline" size="sm" className="hidden border-stone-200 text-stone-700 sm:inline-flex" onClick={() => navigate("/")}>
              View marketing site
            </Button>
            <div className="flex items-center gap-2 border-l border-stone-200 pl-3">
              <span className="hidden text-sm text-stone-700 sm:block">{session?.user?.name}</span>
              <Button variant="ghost" size="icon" className="h-11 w-11 text-stone-500" onClick={async () => { await logout(); navigate(hostUrl(ADMIN_HOST, "/login")) }} aria-label="Log out">
                <LogOut className="h-4 w-4" />
              </Button>
            </div>
          </div>
        </div>
      </header>

      <div className="flex">
        {/* sidebar */}
        <aside className={cn(
          "fixed inset-y-14 left-0 z-20 flex w-60 shrink-0 flex-col border-r border-stone-200 bg-white transition-transform lg:static lg:inset-auto lg:h-[calc(100vh-56px)] lg:translate-x-0",
          sidebarOpen ? "translate-x-0" : "-translate-x-full",
        )}>
          <nav className="flex-1 overflow-y-auto p-3" aria-label="Platform admin">
            {NAV_GROUPS.map((group) => (
              <div key={group.label ?? "overview"} className={group.label ? "mt-5" : undefined}>
                {group.label && (
                  <p className="mb-1 px-3 text-[11px] font-medium uppercase tracking-wide text-stone-500">{group.label}</p>
                )}
                {group.items.map((item) => {
                  const active = pageKey === item.key
                  return (
                    <button
                      key={item.key}
                      onClick={() => go(item.key)}
                      aria-current={active ? "page" : undefined}
                      className={cn(
                        "mb-0.5 flex w-full items-center gap-2.5 rounded-md px-3 py-2 text-left text-sm transition-colors duration-150 ease-out",
                        active ? "bg-emerald-50 font-medium text-emerald-700" : "text-stone-600 hover:bg-stone-100 hover:text-stone-900",
                      )}
                    >
                      <item.icon className="h-4 w-4" />
                      {item.label}
                    </button>
                  )
                })}
              </div>
            ))}
          </nav>
          <div className="mx-3 mb-3 rounded-lg border border-stone-200 bg-stone-50 p-3">
            <p className="text-[11px] font-medium uppercase tracking-wide text-stone-500">Signed in as</p>
            <p className="mt-1 truncate text-xs text-stone-700">{session?.user?.email}</p>
            <p className="truncate text-[11px] text-stone-500">{session?.user?.roleLabel}</p>
          </div>
        </aside>
        {sidebarOpen && <div className="fixed inset-14 z-10 bg-black/20 lg:hidden" onClick={() => setSidebarOpen(false)} aria-hidden />}

        {/* content */}
        <main className="min-w-0 flex-1 p-4 lg:p-6">
          {pageKey === "dashboard" && <OverviewPage go={go} />}
          {pageKey === "tenants" && (detailId
            ? <TenantDetailPage id={detailId} onBack={() => go("tenants")} />
            : <TenantListPage onCreate={() => go("tenants")} onOpen={(id) => go(`tenants/${id}`)} />)}
          {pageKey === "subscriptions" && <SubscriptionsPage />}
          {pageKey === "payments" && <PaymentsPage />}
          {pageKey === "plans" && <PlansPage />}
          {pageKey === "users" && <PlatformUsersPage />}
          {pageKey === "audit" && <AuditLogsPage />}
          {pageKey === "settings" && <PlatformSettingsPage />}
          {pageKey === "monitoring" && <MonitoringPage />}
        </main>
      </div>
    </div>
  )
}

// ---------------- Dashboard ----------------
function OverviewPage({ go }: { go: (r: string) => void }) {
  const { data, loading, error, refresh } = useApi<{
    stats: { totalTenants: number; active: number; trialing: number; suspended: number; pastDue: number; totalEmployees: number; mrr: number; arr: number; newThisMonth: number }
    growth: { month: string; count: number }[]
    revenue: { month: string; amount: number }[]
    planBreakdown: Record<string, number>
    recentActivities: Array<{ id: string; actorEmail: string; actorRole: string | null; action: string; tenantSlug: string | null; tenantName: string | null; createdAt: string; meta: Record<string, unknown> | null }>
    plans: Array<{ id: string; name: string; code: string; priceMonthly: number; subscribers: number }>
  }>("/api/v1/platform/overview")

  if (loading) return <div className="space-y-4"><PageHeader title="Platform dashboard" /><LoadingRows rows={8} /></div>
  if (error || !data) return <ErrorState message={error || "Failed to load overview"} onRetry={refresh} />

  const s = data.stats
  const planTotal = Object.values(data.planBreakdown).reduce((a, b) => a + b, 0)
  return (
    <div className="space-y-5">
      <PageHeader
        title="Platform dashboard"
        description="Health of the WorkZenHR SaaS business — organizations, subscriptions and revenue."
        actions={<Button size="sm" className="bg-emerald-700 hover:bg-emerald-800" onClick={() => go("tenants")}><Plus className="mr-1.5 h-4 w-4" />New organization</Button>}
      />
      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <StatCard label="Total organizations" value={s.totalTenants} sub={`${s.newThisMonth} new this month`} />
        <StatCard label="Live workspaces" value={s.active + s.trialing} sub={`${s.trialing} trialing · ${s.suspended} suspended · ${s.pastDue} past due`} />
        <StatCard label="Total employees" value={s.totalEmployees.toLocaleString("en-IN")} sub={`Across ${s.totalTenants} workspaces`} />
        <StatCard label="MRR" value={compactMoney(s.mrr)} sub={`ARR ${compactMoney(s.arr)} · ${s.totalEmployees.toLocaleString("en-IN")} seats`} />
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        <div className="rounded-lg border border-stone-200 bg-white p-5">
          <div className="mb-4 flex items-baseline justify-between">
            <h3 className="text-sm font-semibold tracking-tight">Tenant growth</h3>
            <span className="text-xs text-stone-500">last 12 months</span>
          </div>
          <div className="h-48">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={data.growth} margin={{ top: 18, right: 4, bottom: 0, left: -20 }}>
                <CartesianGrid strokeDasharray="3 3" stroke="#e7e5e4" vertical={false} />
                <XAxis dataKey="month" tick={{ fontSize: 11, fill: "#78716c" }} axisLine={false} tickLine={false} interval={"preserveStartEnd"} />
                <YAxis tick={{ fontSize: 11, fill: "#78716c" }} axisLine={false} tickLine={false} allowDecimals={false} domain={[0, "dataMax"]} width={28} />
                <ChartTooltip cursor={{ fill: "#f5f5f4" }} contentStyle={{ fontSize: 12, borderRadius: 6, border: "1px solid #e7e5e4", background: "#ffffff", padding: "6px 10px" }} />
                <Bar dataKey="count" name="New tenants" fill="#059669" radius={[3, 3, 0, 0]} maxBarSize={24}>
                  <LabelList dataKey="count" position="top" style={{ fontSize: 11, fill: "#78716c", fontWeight: 600 }} formatter={(v: number) => v} />
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>
        <div className="rounded-lg border border-stone-200 bg-white p-5">
          <div className="mb-4 flex items-baseline justify-between">
            <h3 className="text-sm font-semibold tracking-tight">Collected revenue</h3>
            <span className="text-xs text-stone-500">last 6 months</span>
          </div>
          <div className="h-48">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={data.revenue} margin={{ top: 18, right: 4, bottom: 0, left: -8 }}>
                <CartesianGrid strokeDasharray="3 3" stroke="#e7e5e4" vertical={false} />
                <XAxis dataKey="month" tick={{ fontSize: 11, fill: "#78716c" }} axisLine={false} tickLine={false} interval={"preserveStartEnd"} />
                <YAxis tick={{ fontSize: 11, fill: "#78716c" }} axisLine={false} tickLine={false} domain={[0, "dataMax"]} tickFormatter={(v) => compactMoney(v)} width={58} />
                <ChartTooltip cursor={{ fill: "#f5f5f4" }} contentStyle={{ fontSize: 12, borderRadius: 6, border: "1px solid #e7e5e4", background: "#ffffff", padding: "6px 10px" }} formatter={(v) => [money(Number(v)), "Collected"]} />
                <Bar dataKey="amount" name="Revenue" fill="#059669" radius={[3, 3, 0, 0]} maxBarSize={24}>
                  <LabelList dataKey="amount" position="top" style={{ fontSize: 11, fill: "#78716c", fontWeight: 600 }} formatter={(v: number) => compactMoney(v)} />
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>
      </div>

      <div className="grid gap-4 lg:grid-cols-3">
        <div className="rounded-lg border border-stone-200 bg-white p-5 lg:col-span-1">
          <h3 className="mb-3 text-sm font-semibold tracking-tight">Plan distribution</h3>
          <div className="space-y-3">
            {data.plans.map((p) => {
              const count = data.planBreakdown[p.code] || 0
              const pct = planTotal > 0 ? Math.round((count / planTotal) * 100) : 0
              return (
                <div key={p.id} className="space-y-1">
                  <div className="flex items-center justify-between text-sm">
                    <span className="text-stone-600">{p.name}</span>
                    <span className="font-medium tabular-nums text-stone-900">{count} {count === 1 ? "org" : "orgs"}</span>
                  </div>
                  <div className="h-1 rounded-full bg-stone-100">
                    <div className="h-1 rounded-full bg-emerald-600" style={{ width: `${pct}%` }} />
                  </div>
                </div>
              )
            })}
          </div>
          <div className="mt-4 border-t border-stone-100 pt-3 text-xs tabular-nums text-stone-500">
            Revenue model: {money(249)}–{money(699)} per employee / month
          </div>
        </div>
        <div className="rounded-lg border border-stone-200 bg-white lg:col-span-2">
          <div className="flex items-center justify-between border-b border-stone-100 px-5 py-3.5">
            <h3 className="text-sm font-semibold tracking-tight">Recent platform activity</h3>
            <button onClick={() => go("audit")} className="text-xs font-medium text-emerald-700 transition-colors duration-150 hover:text-emerald-800 hover:underline">View all</button>
          </div>
          {data.recentActivities.length === 0 ? (
            <div className="p-4"><EmptyState title="No activity yet" /></div>
          ) : (
            <ul className="divide-y divide-stone-100 max-h-72 overflow-y-auto">
              {data.recentActivities.map((a) => (
                <li key={a.id} className="flex items-start justify-between gap-3 px-5 py-2.5 text-sm">
                  <div className="min-w-0">
                    <p className="truncate"><span className="font-medium text-stone-800">{a.actorEmail}</span> <span className="text-stone-500">{a.action.replace(/[._]/g, " ")}</span></p>
                    {a.tenantName && <p className="text-xs text-stone-500">{a.tenantName}</p>}
                  </div>
                  <span className="shrink-0 text-xs tabular-nums text-stone-500">{fmtDateTime(a.createdAt)}</span>
                </li>
              ))}
            </ul>
          )}
        </div>
      </div>
    </div>
  )
}
