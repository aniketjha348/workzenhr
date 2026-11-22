"use client"
// Tenant organization dashboard
import { formatDistanceToNow } from "date-fns"
import { useApi } from "@/lib/client/api"
import { fmtDate, fmtDateTime, money, periodLabel } from "@/lib/client/format"
import { PageHeader, StatCard, StatusBadge, EmployeeAvatar, EmptyState, ErrorState } from "@/components/hrms/primitives"
import { StatusPill } from "@/components/hrms/tenant-app"
import { Bar, BarChart, CartesianGrid, LabelList, ResponsiveContainer, Tooltip as ChartTooltip, XAxis, YAxis } from "recharts"
import { Cake, Award, Wallet, UserCheck, CalendarDays, Activity } from "lucide-react"

interface DashData {
  org: { name: string; slug: string }
  today: { date: string; present: number; absent: number; onLeave: number; notMarked: number; total: number; attendanceRate: number }
  pendingApprovals: { leaves: number; interviews: number }
  pendingLeaveRequests: Array<{ id: string; employee: { firstName: string; lastName: string; employeeCode: string }; leaveType: { name: string; code: string }; startDate: string; days: number }>
  birthdays: Array<{ id: string; name: string; code: string; date: string; inDays: number | null; department: string | null }>
  anniversaries: Array<{ id: string; name: string; code: string; date: string; years: number; inDays: number }>
  deptStats: Array<{ id: string; name: string; count: number }>
  recruitment: { openJobs: number; totalJobs: number; stageBreakup: Array<{ stage: string; count: number }> }
  payroll: { period: string; status: string; totalNet: number } | null
  upcomingHolidays: Array<{ id: string; name: string; date: string; type: string }>
  recentActivities: Array<{ id: string; actorEmail: string; action: string; entityType: string | null; createdAt: string }>
  leaveTypes: Array<{ id: string; code: string; name: string }>
}

/** Compact relative timestamp for activity feeds ("5d ago"); full time on hover. */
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

  if (loading) {
    return (
      <div className="space-y-5">
        <div className="h-16 animate-pulse rounded-lg bg-stone-100" />
        <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
          {[1, 2, 3, 4].map((i) => <div key={i} className="h-28 animate-pulse rounded-lg bg-stone-100" />)}
        </div>
        <div className="grid gap-4 lg:grid-cols-3">
          <div className="h-80 animate-pulse rounded-lg bg-stone-100 lg:col-span-2" />
          <div className="h-80 animate-pulse rounded-lg bg-stone-100" />
        </div>
      </div>
    )
  }
  if (error || !data) return <ErrorState message={error || "Couldn't load the dashboard"} onRetry={refresh} />

  const t = data.today
  const deptChart = data.deptStats.filter((d) => d.count > 0)

  return (
    <div className="space-y-5">
      <PageHeader
        title={`Good ${new Date().getHours() < 12 ? "morning" : new Date().getHours() < 17 ? "afternoon" : "evening"} — ${data.org.name}`}
        description={`${t.total} employees · ${t.attendanceRate}% attendance (14d) · ${new Date().toLocaleDateString("en-IN", { weekday: "long", day: "numeric", month: "long", year: "numeric" })}`}
      />

      <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
        <StatCard label="Total employees" value={t.total} sub={`${t.attendanceRate}% attendance (14d)`} onClick={() => go("employees")} />
        <StatCard label="Present today" value={t.present} sub={t.total > 0 && t.present === 0 && t.absent === 0 ? <span className="font-medium text-emerald-700 underline-offset-2 hover:underline">{t.notMarked} to mark — open attendance</span> : `${t.absent} absent · ${t.notMarked} not marked`} onClick={() => go("attendance")} />
        <StatCard label="On leave today" value={t.onLeave} sub="Approved leave spanning today" onClick={() => go("leave")} />
        <StatCard label="Pending approvals" value={data.pendingApprovals.leaves} sub={<span className="font-medium text-emerald-700 underline-offset-2 hover:underline">{data.pendingApprovals.interviews} interviews scheduled — review</span>} onClick={() => go("leave")} />
      </div>

      <div className="grid gap-4 lg:grid-cols-3">
        {/* attendance overview chart */}
        <div className="rounded-lg border border-stone-200 bg-white p-5 lg:col-span-2">
          <div className="mb-4 flex items-center justify-between">
            <h3 className="text-sm font-semibold">Department distribution</h3>
            <span className="text-xs text-stone-500">headcount by department</span>
          </div>
          <div className="h-60">
            {deptChart.length > 0 ? (
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={deptChart} margin={{ top: 18, right: 4, bottom: 0, left: -22 }}>
                  <CartesianGrid stroke="#f5f5f4" vertical={false} />
                  <XAxis dataKey="name" tick={{ fontSize: 11, fill: "#78716c" }} axisLine={{ stroke: "#e7e5e4" }} tickLine={false} interval={0} angle={-18} textAnchor="end" height={44} />
                  <YAxis tick={{ fontSize: 11, fill: "#78716c" }} axisLine={false} tickLine={false} allowDecimals={false} domain={[0, "dataMax"]} width={30} />
                  <ChartTooltip cursor={{ fill: "#f5f5f4" }} contentStyle={{ fontSize: 12, borderRadius: 6, border: "1px solid #e7e5e4", backgroundColor: "#ffffff" }} labelStyle={{ fontSize: 11, color: "#78716c" }} itemStyle={{ fontSize: 12, color: "#1c1917" }} />
                  <Bar dataKey="count" name="Employees" fill="#059669" radius={[8, 8, 0, 0]} maxBarSize={34} isAnimationActive={false}>
                    <LabelList dataKey="count" position="top" style={{ fontSize: 11, fill: "#78716c", fontWeight: 600 }} formatter={(v: number) => v} />
                  </Bar>
                </BarChart>
              </ResponsiveContainer>
            ) : <EmptyState title="No departments yet" description="Create departments under Organization." />}
          </div>
        </div>

        {/* pending leave approvals */}
        <div className="rounded-lg border border-stone-200 bg-white lg:col-span-1">
          <div className="flex items-center justify-between border-b border-stone-100 px-5 py-3.5">
            <h3 className="text-sm font-semibold">Pending leave approvals</h3>
            <button onClick={() => go("leave")} className="text-xs font-medium text-emerald-700 hover:underline">Review</button>
          </div>
          {data.pendingLeaveRequests.length === 0 ? (
            <div className="p-4"><EmptyState title="Nothing waiting" description="No pending leave requests." icon={<UserCheck className="h-5 w-5" />} /></div>
          ) : (
            <ul className="divide-y divide-stone-100">
              {data.pendingLeaveRequests.map((r) => (
                <li key={r.id} className="flex items-center gap-3 px-5 py-2.5">
                  <EmployeeAvatar name={`${r.employee.firstName} ${r.employee.lastName}`} id={r.employee.employeeCode} size="sm" />
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-sm font-medium">{r.employee.firstName} {r.employee.lastName}</p>
                    <p className="text-xs tabular-nums text-stone-500">{r.leaveType.code} · {r.days}d from {fmtDate(r.startDate)}</p>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </div>
      </div>

      <div className="grid gap-4 lg:grid-cols-3">
        {/* birthdays & anniversaries */}
        <div className="space-y-4">
          <div className="rounded-lg border border-stone-200 bg-white p-5">
            <h3 className="mb-2 flex items-center gap-2 text-sm font-semibold"><Cake className="h-4 w-4 text-stone-500" />Upcoming birthdays</h3>
            <ul className="divide-y divide-stone-100">
              {data.birthdays.map((b) => (
                <li key={b.id} className="flex items-center justify-between gap-3 py-2.5">
                  <div className="min-w-0">
                    <p className="truncate text-sm text-stone-900">{b.name}</p>
                    <p className="text-xs text-stone-500">{b.code} · {b.department || "—"}</p>
                  </div>
                  <span className="shrink-0 rounded-full bg-stone-100 px-2 py-0.5 text-[11px] font-medium tabular-nums text-stone-600">{b.inDays === 0 ? "today" : `in ${b.inDays}d`}</span>
                </li>
              ))}
              {data.birthdays.length === 0 && <li className="py-2 text-sm text-stone-500">None in the next 14 days</li>}
            </ul>
          </div>
          <div className="rounded-lg border border-stone-200 bg-white p-5">
            <h3 className="mb-2 flex items-center gap-2 text-sm font-semibold"><Award className="h-4 w-4 text-stone-500" />Work anniversaries</h3>
            <ul className="divide-y divide-stone-100">
              {data.anniversaries.map((a) => (
                <li key={a.id} className="flex items-center justify-between gap-3 py-2.5">
                  <div className="min-w-0">
                    <p className="truncate text-sm text-stone-900">{a.name}</p>
                    <p className="text-xs tabular-nums text-stone-500">{a.years} {a.years === 1 ? "year" : "years"} · {a.code}</p>
                  </div>
                  <span className="shrink-0 rounded-full bg-stone-100 px-2 py-0.5 text-[11px] font-medium tabular-nums text-stone-600">in {a.inDays}d</span>
                </li>
              ))}
              {data.anniversaries.length === 0 && <li className="py-2 text-sm text-stone-500">None in the next 14 days</li>}
            </ul>
          </div>
        </div>

        {/* recruitment + payroll */}
        <div className="space-y-4 lg:col-span-1">
          <div className="rounded-lg border border-stone-200 bg-white p-5">
            <div className="mb-3 flex items-center justify-between">
              <h3 className="text-sm font-semibold">Recruitment</h3>
              <button onClick={() => go("recruitment")} className="text-xs font-medium text-emerald-700 hover:underline">Open ATS</button>
            </div>
            <div className="mb-3 flex gap-4 text-sm">
              <span className="text-stone-500">Open jobs <span className="font-semibold tabular-nums text-stone-900">{data.recruitment.openJobs}</span></span>
              <span className="text-stone-500">Total jobs <span className="font-semibold tabular-nums text-stone-900">{data.recruitment.totalJobs}</span></span>
            </div>
            <div className="divide-y divide-stone-100">
              {data.recruitment.stageBreakup.map((s) => (
                <div key={s.stage} className="flex items-center justify-between gap-3 py-2 text-sm">
                  <StatusPill status={s.stage} />
                  <span className="tabular-nums text-stone-600">{s.count}</span>
                </div>
              ))}
              {data.recruitment.stageBreakup.length === 0 && <p className="py-2 text-sm text-stone-500">No applications yet</p>}
            </div>
          </div>
          <div className="rounded-lg border border-stone-200 bg-white p-5">
            <h3 className="mb-3 flex items-center gap-2 text-sm font-semibold"><Wallet className="h-4 w-4 text-stone-500" />Payroll</h3>
            {data.payroll ? (
              <div className="flex items-center justify-between gap-4">
                <div>
                  <p className="text-sm font-medium text-stone-900">{periodLabel(data.payroll.period)}</p>
                  <div className="mt-1"><StatusPill status={data.payroll.status} /></div>
                </div>
                <div className="text-right">
                  <p className="text-base font-semibold tracking-tight tabular-nums text-stone-900">{money(data.payroll.totalNet)}</p>
                  <button onClick={() => go("payroll")} className="mt-0.5 text-xs font-medium text-emerald-700 hover:underline">Open payroll</button>
                </div>
              </div>
            ) : (
              <p className="text-sm text-stone-500">No payroll run for this month yet. <button className="font-medium text-emerald-700 hover:underline" onClick={() => go("payroll")}>Start one</button></p>
            )}
          </div>
        </div>

        {/* holidays + activity */}
        <div className="space-y-4">
          <div className="rounded-lg border border-stone-200 bg-white p-5">
            <h3 className="mb-2 flex items-center gap-2 text-sm font-semibold"><CalendarDays className="h-4 w-4 text-stone-500" />Upcoming holidays</h3>
            <ul className="divide-y divide-stone-100">
              {data.upcomingHolidays.map((h) => (
                <li key={h.id} className="flex items-center justify-between gap-3 py-2.5 text-sm">
                  <span className="truncate">{h.name}</span>
                  <span className="shrink-0 text-xs tabular-nums text-stone-500">{fmtDate(h.date)}</span>
                </li>
              ))}
              {data.upcomingHolidays.length === 0 && <li className="py-2 text-sm text-stone-500">None scheduled</li>}
            </ul>
          </div>
          <div className="rounded-lg border border-stone-200 bg-white p-5">
            <h3 className="mb-2 flex items-center gap-2 text-sm font-semibold"><Activity className="h-4 w-4 text-stone-500" />Recent activity</h3>
            <ul className="divide-y divide-stone-100">
              {data.recentActivities.map((a) => (
                <li key={a.id} className="flex items-center justify-between gap-3 py-2.5 text-sm">
                  <span className="min-w-0 truncate text-stone-600"><span className="font-medium text-stone-800">{a.actorEmail.split("@")[0]}</span> {a.action.replace(/[._]/g, " ")}</span>
                  <span className="shrink-0 text-xs tabular-nums text-stone-500" title={fmtDateTime(a.createdAt)}>{timeAgo(a.createdAt)}</span>
                </li>
              ))}
              {data.recentActivities.length === 0 && <li className="py-2 text-sm text-stone-500">No activity yet</li>}
            </ul>
          </div>
        </div>
      </div>
    </div>
  )
}
