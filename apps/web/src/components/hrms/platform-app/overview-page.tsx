"use client"
import { Button } from "@/components/ui/button"
import { useApi } from "@/lib/client/api"
import { compactMoney, fmtDateTime, money } from "@/lib/client/format"
import { PageHeader, StatCard, EmptyState, ErrorState, LoadingRows } from "@/components/hrms/primitives"
import { Plus } from "lucide-react"
import { Bar, BarChart, CartesianGrid, LabelList, ResponsiveContainer, Tooltip as ChartTooltip, XAxis, YAxis } from "recharts"
import { PLANS } from "@/lib/plans"

const PAID_PRICES = PLANS.filter((p) => p.priceMonthly > 0).map((p) => p.priceMonthly)
const PRICE_MIN = Math.min(...PAID_PRICES)
const PRICE_MAX = Math.max(...PAID_PRICES)

// ---------------- Dashboard ----------------
export function OverviewPage({ go }: { go: (r: string) => void }) {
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
        <StatCard label="Live workspaces" value={s.active + s.trialing} sub={`${s.trialing} trialing, ${s.suspended} suspended, ${s.pastDue} past due`} />
        <StatCard label="Total employees" value={s.totalEmployees.toLocaleString("en-IN")} sub={`Across ${s.totalTenants} workspaces`} />
        <StatCard label="MRR" value={compactMoney(s.mrr)} sub={`ARR ${compactMoney(s.arr)}, ${s.totalEmployees.toLocaleString("en-IN")} seats`} />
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
            Revenue model: {money(PRICE_MIN)}–{money(PRICE_MAX)} per employee / month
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
            <ul className="custom-scrollbar divide-y divide-stone-100 max-h-72 overflow-y-auto">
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
