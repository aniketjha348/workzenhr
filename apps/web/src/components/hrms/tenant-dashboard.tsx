"use client"
// Tenant organization dashboard — enterprise 3-zone layout:
// 1) Today at a glance  2) Needs your action  3) Insights & context
import { formatDistanceToNow } from "date-fns"
import { useApi } from "@/lib/client/api"
import { fmtDate, money, periodLabel } from "@/lib/client/format"
import { PageHeader, StatusBadge, EmployeeAvatar, EmptyState, ErrorState } from "@/components/hrms/primitives"
import { StatusPill } from "@/components/hrms/tenant-app"
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip as ChartTooltip, XAxis, YAxis } from "recharts"
import { Activity, ArrowRight, Award, CalendarDays, Cake, ClipboardCheck, UserCheck, Users, Wallet } from "lucide-react"
import { PriorityActions, LeaveApprovalRow, type PriorityAction } from "@/components/hrms/tenant-dashboard/priority-actions"
import { DashboardSkeleton } from "@/components/hrms/tenant-dashboard/skeleton"
import { InsightCard } from "@/components/hrms/tenant-dashboard/insight-card"

interface DashData {
  org: { name: string; slug: string }
  today: { date: string; present: number; absent: number; onLeave: number; notMarked: number; total: number; attendanceRate: number; isWeekend: boolean }
  pendingApprovals: { leaves: number; interviews: number }
  pendingLeaveRequests: Array<{ id: string; employee: { firstName: string; lastName: string; employeeCode: string }; leaveType: { name: string; code: string }; startDate: string; days: number }>
  birthdays: Array<{ id: string; name: string; code: string; date: string; inDays: number | null; department: string | null }>
  anniversaries: Array<{ id: string; name: string; code: string; date: string; years: number; inDays: number }>
  deptStats: Array<{ id: string; name: string; count: number }>
  recruitment: { openJobs: number; totalJobs: number; stageBreakup: Array<{ stage: string; count: number }> } | null
  payroll: { period: string; status: string; totalNet: number } | null
  upcomingHolidays: Array<{ id: string; name: string; date: string; type: string }>
  recentActivities: Array<{ id: string; actorEmail: string; action: string; entityType: string | null; createdAt: string }>
  leaveTypes: Array<{ id: string; code: string; name: string }>
}

function timeAgo(iso: string): string {
  const dt = new Date(iso)
  if (Number.isNaN(dt.getTime())) return ""
  const diffMs = Date.now() - dt.getTime()
  const mins = Math.round(diffMs / 60000)
  if (mins < 1) return "just now"
  if (mins < 60) return `${mins}m ago`
  const hours = Math.round(mins / 60)
  if (hours < 24) return `${hours}h ago`
  const days = Math.round(hours / 24)
  if (days < 30) return `${days}d ago`
  return formatDistanceToNow(dt, { addSuffix: true })
}

export function TenantDashboardPage({ go }: { go: (r: string) => void }) {
  const { data, loading, error, refresh } = useApi<DashData>("/api/v1/tenant/dashboard")
  const todayDate = new Date().toLocaleDateString("en-IN", { weekday: "long", day: "numeric", month: "long", year: "numeric" })
  if (loading) return <DashboardSkeleton />
  if (error || !data) return <ErrorState message={error || "Couldn't load the dashboard"} onRetry={refresh} />

  const t = data.today
  const deptChart = data.deptStats.filter((d) => d.count > 0)
  const actions: PriorityAction[] = []
  if (data.pendingApprovals.leaves > 0) actions.push({ id: "leave", icon: UserCheck, title: "Leave approvals", detail: `${data.pendingApprovals.leaves} request${data.pendingApprovals.leaves === 1 ? "" : "s"} waiting on you`, count: data.pendingApprovals.leaves, tone: "amber", onClick: () => go("leave") })
  if (data.pendingApprovals.interviews > 0) actions.push({ id: "interviews", icon: CalendarDays, title: "Interviews to review", detail: `${data.pendingApprovals.interviews} scheduled interview${data.pendingApprovals.interviews === 1 ? "" : "s"}`, count: data.pendingApprovals.interviews, tone: "emerald", onClick: () => go("recruitment") })
  if (t.notMarked > 0 && !t.isWeekend) actions.push({ id: "attendance", icon: ClipboardCheck, title: "Attendance not marked", detail: `${t.notMarked} employee${t.notMarked === 1 ? "" : "s"} without a punch today`, count: t.notMarked, tone: "rose", onClick: () => go("attendance") })
  if (data.payroll && data.payroll.status === "DRAFT") actions.push({ id: "payroll", icon: Wallet, title: "Payroll draft ready", detail: `${periodLabel(data.payroll.period)} · ${money(data.payroll.totalNet)} net`, tone: "amber", onClick: () => go("payroll") })

  return (
    <div className="space-y-6">
      <PageHeader
        title={`Good ${new Date().getHours() < 12 ? "morning" : new Date().getHours() < 17 ? "afternoon" : "evening"}, ${data.org.name}`}
        description={todayDate}
      />

      {/* ZONE 1 — Today at a glance */}
      <section aria-labelledby="today-heading">
        <h2 id="today-heading" className="mb-3 text-xs font-semibold uppercase tracking-wider text-stone-500">Today at a glance</h2>
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <InsightCard label="Headcount" value={t.total} hint="Active employees" icon={Users} onClick={() => go("employees")} />
          <InsightCard label="Attendance" value={`${t.attendanceRate}%`} hint="14-day attendance rate" icon={Activity} tone="positive" onClick={() => go("attendance")} />
          <InsightCard label="On leave" value={t.onLeave} hint="Approved leave today" icon={CalendarDays} onClick={() => go("leave")} />
          <InsightCard label="Not marked" value={t.notMarked} hint={t.isWeekend ? "Weekend" : t.notMarked > 0 ? "Needs attention" : "All marked"} icon={ClipboardCheck} tone={t.notMarked > 0 && !t.isWeekend ? "warning" : "default"} onClick={() => go("attendance")} />
        </div>
      </section>

      {/* ZONE 2 — Needs your action */}
      <section aria-labelledby="actions-heading" className="grid gap-4 lg:grid-cols-3">
        <div className="overflow-hidden rounded-lg border border-stone-200 bg-white lg:col-span-2">
          <div className="flex items-center justify-between border-b border-stone-100 px-5 py-3.5">
            <h2 id="actions-heading" className="flex items-center gap-2 text-sm font-semibold text-stone-900"><ClipboardCheck className="h-4 w-4 text-emerald-700" aria-hidden />Needs your action</h2>
            <span className="text-xs tabular-nums text-stone-500">{actions.length} item{actions.length === 1 ? "" : "s"}</span>
          </div>
          <PriorityActions actions={actions} />
        </div>

        <div className="overflow-hidden rounded-lg border border-stone-200 bg-white">
          <div className="flex items-center justify-between border-b border-stone-100 px-5 py-3.5">
            <h3 className="text-sm font-semibold text-stone-900">Leave requests</h3>
            <button onClick={() => go("leave")} className="text-xs font-medium text-emerald-700 hover:underline">Review all</button>
          </div>
          {data.pendingLeaveRequests.length === 0 ? (
            <div className="p-4"><EmptyState title="Nothing waiting" description="No pending leave requests." icon={<UserCheck className="h-5 w-5" />} /></div>
          ) : (
            <ul className="divide-y divide-stone-100">
              {data.pendingLeaveRequests.slice(0, 4).map((r) => (
                <LeaveApprovalRow key={r.id} name={`${r.employee.firstName} ${r.employee.lastName}`} code={r.employee.employeeCode} meta={`${r.leaveType.code} · ${r.days}d from ${fmtDate(r.startDate)}`} onClick={() => go("leave")} />
              ))}
            </ul>
          )}
        </div>
      </section>

      {/* ZONE 3 — Insights & context */}
      <section aria-labelledby="insights-heading">
        <h2 id="insights-heading" className="mb-3 text-xs font-semibold uppercase tracking-wider text-stone-500">Insights & context</h2>
        <div className="grid gap-4 lg:grid-cols-3">
          <div className="rounded-lg border border-stone-200 bg-white p-5 lg:col-span-2">
            <div className="mb-4 flex items-center justify-between">
              <h3 className="text-sm font-semibold text-stone-900">Department distribution</h3>
              <span className="text-xs text-stone-500">headcount by department</span>
            </div>
            <div className="h-56">
              {deptChart.length > 0 ? (
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={deptChart} margin={{ top: 8, right: 4, bottom: 0, left: -22 }}>
                    <CartesianGrid stroke="#f5f5f4" vertical={false} />
                    <XAxis dataKey="name" tick={{ fontSize: 11, fill: "#78716c" }} axisLine={{ stroke: "#e7e5e4" }} tickLine={false} interval={0} angle={-18} textAnchor="end" height={44} />
                    <YAxis tick={{ fontSize: 11, fill: "#78716c" }} axisLine={false} tickLine={false} allowDecimals={false} domain={[0, "dataMax"]} width={30} />
                    <ChartTooltip cursor={{ fill: "#f5f5f4" }} contentStyle={{ fontSize: 12, borderRadius: 6, border: "1px solid #e7e5e4", backgroundColor: "#ffffff" }} />
                    <Bar dataKey="count" name="Employees" fill="#059669" radius={[6, 6, 0, 0]} maxBarSize={30} isAnimationActive={false} />
                  </BarChart>
                </ResponsiveContainer>
              ) : <EmptyState title="No departments yet" description="Create departments under Organization." />}
            </div>
          </div>

          <div className="space-y-4">
            {data.payroll && (
              <div className="rounded-lg border border-stone-200 bg-white p-5">
                <div className="flex items-center gap-2 text-sm font-semibold text-stone-900"><Wallet className="h-4 w-4 text-stone-500" aria-hidden />Payroll</div>
                <p className="mt-3 text-xl font-semibold tabular-nums text-stone-900">{money(data.payroll.totalNet)}</p>
                <div className="mt-1 flex items-center justify-between">
                  <span className="text-xs text-stone-500">{periodLabel(data.payroll.period)}</span>
                  <StatusPill status={data.payroll.status} />
                </div>
                <button onClick={() => go("payroll")} className="mt-3 inline-flex items-center gap-1 text-xs font-medium text-emerald-700 hover:underline">Open payroll <ArrowRight className="h-3.5 w-3.5" aria-hidden /></button>
              </div>
            )}
            {data.recruitment && (
              <div className="rounded-lg border border-stone-200 bg-white p-5">
                <div className="flex items-center justify-between"><h3 className="text-sm font-semibold text-stone-900">Recruitment</h3><button onClick={() => go("recruitment")} className="text-xs font-medium text-emerald-700 hover:underline">Open ATS</button></div>
                <p className="mt-3 text-xl font-semibold tabular-nums text-stone-900">{data.recruitment.openJobs}<span className="ml-1 text-xs font-normal text-stone-500">open roles</span></p>
                <div className="mt-2 flex flex-wrap gap-1.5">
                  {data.recruitment.stageBreakup.slice(0, 4).map((s) => <StatusBadge key={s.stage} status={s.stage} label={`${s.stage.toLowerCase()} ${s.count}`} />)}
                </div>
              </div>
            )}
          </div>
        </div>

        <div className="mt-4 grid gap-4 lg:grid-cols-3">
          <CompactList title="Upcoming birthdays" icon={Cake} items={data.birthdays.map((b) => ({ id: b.id, label: b.name, meta: b.inDays === 0 ? "today" : `in ${b.inDays}d` }))} empty="None in the next 14 days" />
          <CompactList title="Work anniversaries" icon={Award} items={data.anniversaries.map((a) => ({ id: a.id, label: a.name, meta: `${a.years}y · in ${a.inDays}d` }))} empty="None in the next 14 days" />
          <CompactList title="Recent activity" icon={Activity} items={data.recentActivities.map((a) => ({ id: a.id, label: `${a.actorEmail.split("@")[0]} ${a.action.replace(/[._]/g, " ")}`, meta: timeAgo(a.createdAt) }))} empty="No activity yet" />
        </div>
      </section>
    </div>
  )
}

function CompactList({ title, icon: Icon, items, empty }: { title: string; icon: typeof Cake; items: Array<{ id: string; label: string; meta: string }>; empty: string }) {
  return (
    <div className="rounded-lg border border-stone-200 bg-white p-5">
      <h3 className="mb-2 flex items-center gap-2 text-sm font-semibold text-stone-900"><Icon className="h-4 w-4 text-stone-500" aria-hidden />{title}</h3>
      {items.length === 0 ? <p className="py-2 text-sm text-stone-500">{empty}</p> : (
        <ul className="divide-y divide-stone-100">
          {items.slice(0, 5).map((i) => (
            <li key={i.id} className="flex items-center justify-between gap-3 py-2 text-sm">
              <span className="min-w-0 truncate text-stone-700">{i.label}</span>
              <span className="shrink-0 text-xs tabular-nums text-stone-500">{i.meta}</span>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
