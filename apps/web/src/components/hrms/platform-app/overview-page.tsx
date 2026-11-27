"use client"
import { Button } from "@/components/ui/button"
import { useApi } from "@/lib/client/api"
import { compactMoney, fmtDateTime, money } from "@/lib/client/format"
import {PageHeader, StatCard, EmptyState, ErrorState, LoadingRows, Panel } from "@/components/hrms/primitives"
import { Plus } from "lucide-react"
import { Bar, BarChart, CartesianGrid, LabelList, ResponsiveContainer, Tooltip as ChartTooltip, XAxis, YAxis } from "recharts"
import { PLANS } from "@/lib/plans"

const PAID_PRICES = PLANS.filter((p) => p.priceMonthly > 0).map((p) => p.priceMonthly)
const PRICE_MIN = Math.min(...PAID_PRICES)
const PRICE_MAX = Math.max(...PAID_PRICES)

// ---------------- Dashboard ----------------
export function OverviewPage({ go }: { go: (r: string) => void }) {
  const { data, loading, error, refresh } = useApi<{
    stats: { totalTenants: number; active: number; trialing: number; suspended: number; pastDue: number; totalEmployees: number; mrr: number; arr: number; newThisMonth: number; activePaid: number; trialConversions: number }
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
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Platform dashboard"
        description="Health of the WorkZenHR SaaS business — organizations, subscriptions and revenue."
        actions={<Button size="sm" className="bg-primary hover:bg-primary/90" onClick={() => go("tenants")}><Plus className="mr-1.5 h-4 w-4" />New organization</Button>}
      />
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 sm:gap-4 xl:grid-cols-4">
        <StatCard label="Total organizations" value={s.totalTenants} sub={`${s.newThisMonth} new this month`} />
        <StatCard label="Paying organizations" value={s.activePaid} sub={`${s.trialing} on trial, ${s.pastDue} past due`} tone="positive" />
        <StatCard label="Trial organizations" value={s.trialing} sub={`${s.trialConversions} active subscriptions`} />
        <StatCard label="MRR" value={compactMoney(s.mrr)} sub={`ARR ${compactMoney(s.arr)} · ${s.totalEmployees.toLocaleString("en-IN")} billable seats`} />
      </div>

      <div className="grid gap-3 sm:gap-4 lg:grid-cols-2">
        <Panel className="p-4 sm:p-5">
          <div className="mb-4 flex items-baseline justify-between">
            <h3 className="text-sm font-semibold tracking-tight">Tenant growth</h3>
            <span className="text-xs text-muted-foreground">last 12 months</span>
          </div>
          <div className="h-48 sm:h-56">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={data.growth} margin={{ top: 18, right: 4, bottom: 0, left: -20 }}>
                <CartesianGrid strokeDasharray="3 3" stroke="var(--border)" vertical={false} />
                <XAxis dataKey="month" tick={{ fontSize: 11, fill: "var(--muted-foreground)" }} axisLine={false} tickLine={false} interval={"preserveStartEnd"} />
                <YAxis tick={{ fontSize: 11, fill: "var(--muted-foreground)" }} axisLine={false} tickLine={false} allowDecimals={false} domain={[0, "dataMax"]} width={28} />
                <ChartTooltip cursor={{ fill: "var(--muted)" }} contentStyle={{ fontSize: 12, borderRadius: 6, border: "1px solid var(--border)", background: "var(--card)", color: "var(--foreground)", padding: "6px 10px" }} />
                <Bar dataKey="count" name="New tenants" fill="var(--chart-1)" radius={[3, 3, 0, 0]} maxBarSize={24}>
                  <LabelList dataKey="count" position="top" style={{ fontSize: 11, fill: "var(--muted-foreground)", fontWeight: 600 }} formatter={(v: number) => v} />
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          </div>
        </Panel>
        <Panel className="p-4 sm:p-5">
          <div className="mb-4 flex items-baseline justify-between">
            <h3 className="text-sm font-semibold tracking-tight">Collected revenue</h3>
            <span className="text-xs text-muted-foreground">last 6 months</span>
          </div>
          <div className="h-48 sm:h-56">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={data.revenue} margin={{ top: 18, right: 4, bottom: 0, left: -8 }}>
                <CartesianGrid strokeDasharray="3 3" stroke="var(--border)" vertical={false} />
                <XAxis dataKey="month" tick={{ fontSize: 11, fill: "var(--muted-foreground)" }} axisLine={false} tickLine={false} interval={"preserveStartEnd"} />
                <YAxis tick={{ fontSize: 11, fill: "var(--muted-foreground)" }} axisLine={false} tickLine={false} domain={[0, "dataMax"]} tickFormatter={(v) => compactMoney(v)} width={58} />
                <ChartTooltip cursor={{ fill: "var(--muted)" }} contentStyle={{ fontSize: 12, borderRadius: 6, border: "1px solid var(--border)", background: "var(--card)", color: "var(--foreground)", padding: "6px 10px" }} formatter={(v) => [money(Number(v)), "Collected"]} />
                <Bar dataKey="amount" name="Revenue" fill="var(--chart-1)" radius={[3, 3, 0, 0]} maxBarSize={24}>
                  <LabelList dataKey="amount" position="top" style={{ fontSize: 11, fill: "var(--muted-foreground)", fontWeight: 600 }} formatter={(v: number) => compactMoney(v)} />
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          </div>
        </Panel>
      </div>

      <div className="grid gap-3 sm:gap-4 lg:grid-cols-3">
        <Panel className="p-4 sm:p-5 lg:col-span-1">
          <h3 className="mb-3 text-sm font-semibold tracking-tight">Plan distribution</h3>
          <div className="space-y-3">
            {data.plans.map((p) => {
              const count = data.planBreakdown[p.code] || 0
              const pct = planTotal > 0 ? Math.round((count / planTotal) * 100) : 0
              return (
                <div key={p.id} className="space-y-1">
                  <div className="flex items-center justify-between text-sm">
                    <span className="text-muted-foreground">{p.name}</span>
                    <span className="font-medium tabular-nums text-foreground">{count} {count === 1 ? "org" : "orgs"}</span>
                  </div>
                  <div className="h-1 rounded-full bg-muted">
                    <div className="h-1 rounded-full bg-primary" style={{ width: `${pct}%` }} />
                  </div>
                </div>
              )
            })}
          </div>
          <div className="mt-4 border-t border-border/60 pt-3 text-xs tabular-nums text-muted-foreground">
            Revenue model: {money(PRICE_MIN)}–{money(PRICE_MAX)} per employee / month
          </div>
        </Panel>
        <Panel className="lg:col-span-2">
          <div className="flex items-center justify-between border-b border-border/60 px-4 py-3.5 sm:px-5">
            <h3 className="text-sm font-semibold tracking-tight">Recent platform activity</h3>
            <button onClick={() => go("audit")} className="text-xs font-medium text-primary transition-colors duration-150 hover:underline">View all</button>
          </div>
          {data.recentActivities.length === 0 ? (
            <div className="p-4"><EmptyState title="No activity yet" /></div>
          ) : (
            <ul className="custom-scrollbar divide-y divide-border/60 max-h-72 overflow-y-auto">
              {data.recentActivities.map((a) => (
                <li key={a.id} className="flex items-start justify-between gap-3 px-4 py-2.5 text-sm sm:px-5">
                  <div className="min-w-0">
                    <p className="truncate"><span className="font-medium text-foreground">{a.actorEmail}</span> <span className="text-muted-foreground">{a.action.replace(/[._]/g, " ")}</span></p>
                    {a.tenantName && <p className="text-xs text-muted-foreground">{a.tenantName}</p>}
                  </div>
                  <span className="shrink-0 text-xs tabular-nums text-muted-foreground">{fmtDateTime(a.createdAt)}</span>
                </li>
              ))}
            </ul>
          )}
        </Panel>
      </div>
    </div>
  )
}
