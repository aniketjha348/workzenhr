"use client"
// Tenant organization dashboard — enterprise 3-zone layout:
// 1) Today at a glance  2) Needs your action  3) Insights & context
import { useMemo, useState } from "react"
import { formatDistanceToNow } from "date-fns"
import { useApi } from "@/lib/client/api"
import { fmtDate, money, periodLabel } from "@/lib/client/format"
import { useSessionStore } from "@/components/hrms/app-root"
import { PAYROLL_STAFF_ROLES } from "@/lib/roles"
import { permissionsFor } from "@/lib/rbac"
import { PageHeader, StatCard, StatusBadge, EmptyState, ErrorState, Panel } from "@/components/hrms/primitives"
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip as ChartTooltip, XAxis, YAxis } from "recharts"
import { Activity, ArrowRight, Award, CalendarDays, Cake, ClipboardCheck, RefreshCw, UserCheck, Users, Wallet } from "lucide-react"
import { PriorityActions, LeaveApprovalRow, type PriorityAction } from "@/components/hrms/tenant-dashboard/priority-actions"
import { DashboardSkeleton } from "@/components/hrms/tenant-dashboard/skeleton"
import { SetupChecklist } from "@/components/hrms/tenant-dashboard/setup-checklist"
import { LeaveRequestDrawer, type PendingLeave } from "@/components/hrms/tenant-dashboard/leave-request-drawer"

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
  const userName = useSessionStore((s) => s.session?.user?.name)
  const role = useSessionStore((s) => s.session?.user?.role) || "EMPLOYEE"
  const perms = useMemo(() => new Set(permissionsFor(role)), [role])
  const firstName = userName?.trim().split(/\s+/)[0]
  const { data, loading, error, refresh } = useApi<DashData>("/api/v1/tenant/dashboard")
  const [reviewLeave, setReviewLeave] = useState<PendingLeave | null>(null)
  if (loading) return <DashboardSkeleton />
  if (error || !data) return <ErrorState message={error || "Couldn't load the dashboard"} onRetry={refresh} />

  const t = data.today
  // Derive display date and payroll period from the API's tenant-local date,
  // not the browser/server UTC clock (India can be a month ahead at midnight).
  const todayDate = new Date(`${t.date}T12:00:00`).toLocaleDateString("en-IN", { weekday: "long", day: "numeric", month: "long", year: "numeric" })
  const currentPeriod = t.date.slice(0, 7)
  const isNewWorkspace = t.total === 0
  const todayPct = t.total > 0 ? Math.round((t.present / t.total) * 100) : 0
  const deptChart = data.deptStats.filter((d) => d.count > 0)
  const actions: PriorityAction[] = []
  if (data.pendingApprovals.leaves > 0) actions.push({ id: "leave", icon: UserCheck, title: "Leave approvals", detail: `${data.pendingApprovals.leaves} request${data.pendingApprovals.leaves === 1 ? "" : "s"} waiting on you`, count: data.pendingApprovals.leaves, tone: "amber", onClick: () => go("leave?status=PENDING") })
  if (data.pendingApprovals.interviews > 0) actions.push({ id: "interviews", icon: CalendarDays, title: "Interviews to review", detail: `${data.pendingApprovals.interviews} scheduled interview${data.pendingApprovals.interviews === 1 ? "" : "s"}`, count: data.pendingApprovals.interviews, tone: "emerald", onClick: () => go("recruitment") })
  if (t.notMarked > 0 && !t.isWeekend) actions.push({ id: "attendance", icon: ClipboardCheck, title: "Attendance not marked", detail: `${t.notMarked} employee${t.notMarked === 1 ? "" : "s"} without a punch today`, count: t.notMarked, tone: "rose", onClick: () => go("attendance") })
  if (data.payroll && data.payroll.status === "DRAFT") actions.push({ id: "payroll", icon: Wallet, title: "Payroll draft ready", detail: `${periodLabel(data.payroll.period)} · ${money(data.payroll.totalNet)} net`, tone: "amber", onClick: () => go("payroll") })
  // Employees have no payroll run to create; their action is to view payslips.
  if (!data.payroll && PAYROLL_STAFF_ROLES.has(role)) actions.push({ id: "payroll", icon: Wallet, title: "No payroll run yet", detail: `Create a run for ${periodLabel(currentPeriod)} to process this month's payroll.`, tone: "amber", onClick: () => go("payroll") })

  // The API only returns payroll data to payroll staff; keep the card visible
  // for everyone but make its action match what they can actually do.
  const payrollAction = PAYROLL_STAFF_ROLES.has(role)
    ? (data.payroll ? "Open payroll" : "Create a run")
    : "View my payslips"

  return (
    <div className="space-y-5 sm:space-y-6">
      <PageHeader
        title={`Good ${new Date().getHours() < 12 ? "morning" : new Date().getHours() < 17 ? "afternoon" : "evening"}, ${firstName || data.org.name}`}
        description={`${data.org.name} · ${todayDate}`}
        actions={
          <button
            type="button"
            onClick={refresh}
            className="inline-flex h-9 items-center gap-1.5 rounded-md border border-border bg-card px-3 text-xs font-medium text-foreground transition-colors hover:bg-muted focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          >
            <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
            Refresh
          </button>
        }
      />

      {isNewWorkspace ? (
        <SetupChecklist go={go} perms={perms} />
      ) : (
        <>
      {/* ZONE 1 — Today at a glance */}
      <section aria-labelledby="today-heading">
        <h2 id="today-heading" className="mb-3 text-xs font-semibold uppercase tracking-wider text-muted-foreground">Today at a glance</h2>
        <div className="grid gap-3 sm:grid-cols-2 sm:gap-4 lg:grid-cols-4">
          <StatCard label="Headcount" value={t.total} sub="Active employees" icon={<Users className="h-4 w-4" />} onClick={() => go("employees")} />
          <StatCard label="Present today" value={t.present} sub={t.total > 0 ? `${todayPct}% today · ${t.attendanceRate}% 14d avg` : "No employees yet"} icon={<Activity className="h-4 w-4" />} tone="positive" onClick={() => go("attendance")} />
          <StatCard label="On leave" value={t.onLeave} sub={t.absent > 0 ? `${t.absent} marked absent` : "Approved leave today"} icon={<CalendarDays className="h-4 w-4" />} onClick={() => go("leave")} />
          <StatCard label="Not marked" value={t.notMarked} sub={t.isWeekend ? "Weekend" : t.notMarked > 0 ? "Needs attention" : "All marked"} icon={<ClipboardCheck className="h-4 w-4" />} tone={t.notMarked > 0 && !t.isWeekend ? "warning" : "default"} onClick={() => go("attendance")} />
        </div>
      </section>

      {/* ZONE 2 — Needs your action */}
      <section aria-labelledby="actions-heading" className="grid gap-3 sm:gap-4 lg:grid-cols-3">
        <Panel className="overflow-hidden lg:col-span-2 lg:min-h-64">
          <div className="flex items-center justify-between border-b border-border/60 px-5 py-3.5">
            <h2 id="actions-heading" className="flex items-center gap-2 text-sm font-semibold text-foreground"><ClipboardCheck className="h-4 w-4 text-primary" aria-hidden />Needs your action</h2>
            <span className="text-xs tabular-nums text-muted-foreground">
              {(() => {
                const totalItems = actions.reduce((sum, a) => sum + (a.count ?? 1), 0)
                return `${totalItems} item${totalItems === 1 ? "" : "s"}`
              })()}
            </span>
          </div>
          <PriorityActions actions={actions} />
        </Panel>

        <Panel className="overflow-hidden lg:min-h-64">
          <div className="flex items-center justify-between border-b border-border/60 px-5 py-3.5">
            <h3 className="text-sm font-semibold text-foreground">Leave requests</h3>
            <button onClick={() => go("leave")} className="text-xs font-medium text-primary hover:underline">Review all</button>
          </div>
          {data.pendingLeaveRequests.length === 0 ? (
            <div className="p-4"><EmptyState title="Nothing waiting" description="No pending leave requests." icon={<UserCheck className="h-5 w-5" />} /></div>
          ) : (
            <ul className="divide-y divide-border/60">
              {data.pendingLeaveRequests.slice(0, 4).map((r) => (
                <LeaveApprovalRow key={r.id} name={`${r.employee.firstName} ${r.employee.lastName}`} code={r.employee.employeeCode} meta={`${r.leaveType.code} · ${r.days}d from ${fmtDate(r.startDate)}`} onClick={() => setReviewLeave(r)} />
              ))}
            </ul>
          )}
        </Panel>
      </section>

      {/* ZONE 3 — Insights & context */}
      <section aria-labelledby="insights-heading">
        <h2 id="insights-heading" className="mb-3 text-xs font-semibold uppercase tracking-wider text-muted-foreground">Insights & context</h2>
        <div className="grid gap-3 sm:gap-4 lg:grid-cols-3">
          <Panel className="p-4 sm:p-5 lg:col-span-2">
            <div className="mb-4 flex items-center justify-between">
              <h3 className="text-sm font-semibold text-foreground">Department distribution</h3>
              <span className="text-xs text-muted-foreground">headcount by department</span>
            </div>
            <div className="h-56 sm:h-64">
              {deptChart.length > 0 ? (
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={deptChart} margin={{ top: 8, right: 4, bottom: 0, left: -22 }}>
                    <CartesianGrid stroke="var(--border)" vertical={false} />
                    <XAxis dataKey="name" tick={{ fontSize: 11, fill: "var(--muted-foreground)" }} axisLine={{ stroke: "var(--border)" }} tickLine={false} interval={0} angle={-18} textAnchor="end" height={44} />
                    <YAxis tick={{ fontSize: 11, fill: "var(--muted-foreground)" }} axisLine={false} tickLine={false} allowDecimals={false} domain={[0, "dataMax"]} width={30} />
                    <ChartTooltip cursor={{ fill: "var(--muted)" }} contentStyle={{ fontSize: 12, borderRadius: 6, border: "1px solid var(--border)", backgroundColor: "var(--card)", color: "var(--foreground)" }} />
                    <Bar dataKey="count" name="Employees" fill="var(--chart-1)" radius={[6, 6, 0, 0]} maxBarSize={30} isAnimationActive={false} onClick={(entry: { name?: string }) => { if (entry?.name) go(`employees?department=${encodeURIComponent(entry.name)}`) }} className="cursor-pointer" />
                  </BarChart>
                </ResponsiveContainer>
              ) : <EmptyState title="No departments yet" description="Create departments under Organization." />}
            </div>
          </Panel>

          <div className="space-y-3 sm:space-y-4">
            <Panel className="p-4 sm:p-5">
              <div className="flex items-center gap-2 text-sm font-semibold text-foreground"><Wallet className="h-4 w-4 text-muted-foreground" aria-hidden />Payroll</div>
              {data.payroll ? (
                <>
                  <p className="mt-3 text-xl font-semibold tabular-nums text-foreground">{money(data.payroll.totalNet)}</p>
                  <div className="mt-1 flex items-center justify-between">
                    <span className="text-xs text-muted-foreground">{periodLabel(data.payroll.period)}</span>
                    <StatusBadge status={data.payroll.status} />
                  </div>
                </>
              ) : (
                <p className="mt-3 text-sm text-muted-foreground">No run for {periodLabel(currentPeriod)}</p>
              )}
              <button onClick={() => go("payroll")} className="mt-3 inline-flex items-center gap-1 text-xs font-medium text-primary hover:underline">{payrollAction} <ArrowRight className="h-3.5 w-3.5" aria-hidden /></button>
            </Panel>
            {data.recruitment && (
              <Panel className="p-4 sm:p-5">
                <div className="flex items-center justify-between"><h3 className="text-sm font-semibold text-foreground">Recruitment</h3><button onClick={() => go("recruitment")} className="text-xs font-medium text-primary hover:underline">Open ATS</button></div>
                <p className="mt-3 text-xl font-semibold tabular-nums text-foreground">{data.recruitment.openJobs}<span className="ml-1 text-xs font-normal text-muted-foreground">open roles</span></p>
                <div className="mt-2 flex flex-wrap gap-1.5">
                  {data.recruitment.stageBreakup.slice(0, 4).map((s) => <StatusBadge key={s.stage} status={s.stage} label={`${s.stage.toLowerCase()} ${s.count}`} />)}
                </div>
              </Panel>
            )}
          </div>
        </div>

        <div className="mt-3 grid gap-3 sm:mt-4 sm:gap-4 lg:grid-cols-3">
          <CompactList title="Upcoming birthdays" icon={Cake} items={data.birthdays.map((b) => ({ id: b.id, label: b.name, meta: b.inDays === 0 ? "today" : `in ${b.inDays}d` }))} empty="None in the next 14 days" />
          <CompactList title="Work anniversaries" icon={Award} items={data.anniversaries.map((a) => ({ id: a.id, label: a.name, meta: `${a.years}y · in ${a.inDays}d` }))} empty="None in the next 14 days" />
          <CompactList title="Recent activity" icon={Activity} items={data.recentActivities.map((a) => ({ id: a.id, label: `${a.actorEmail.split("@")[0]} ${a.action.replace(/[._]/g, " ")}`, meta: timeAgo(a.createdAt) }))} empty="No activity yet" />
        </div>
      </section>
        </>
      )}
      <LeaveRequestDrawer
        request={reviewLeave}
        onClose={() => setReviewLeave(null)}
        onOpenFull={(id) => { setReviewLeave(null); go(`leave/${id}?status=PENDING`) }}
      />
    </div>
  )
}

function CompactList({ title, icon: Icon, items, empty }: { title: string; icon: typeof Cake; items: Array<{ id: string; label: string; meta: string }>; empty: string }) {
  return (
    <Panel className="p-4 sm:p-5">
      <h3 className="mb-2 flex items-center gap-2 text-sm font-semibold text-foreground"><Icon className="h-4 w-4 text-muted-foreground" aria-hidden />{title}</h3>
      {items.length === 0 ? <p className="py-2 text-sm text-muted-foreground">{empty}</p> : (
        <ul className="divide-y divide-border/60">
          {items.slice(0, 5).map((i) => (
            <li key={i.id} className="flex items-center justify-between gap-3 py-2 text-sm">
              <span className="min-w-0 truncate text-foreground/90">{i.label}</span>
              <span className="shrink-0 text-xs tabular-nums text-muted-foreground">{i.meta}</span>
            </li>
          ))}
        </ul>
      )}
    </Panel>
  )
}
