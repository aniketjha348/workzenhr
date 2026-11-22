"use client"
// Tenant HRMS workspace (#/app) — organization-scoped application shell.
import { useEffect, useMemo, useState } from "react"
import { toast } from "sonner"
import { useSessionStore } from "@/components/hrms/app-root"
import { tenantHost, hostUrl, hostSubPath } from "@/lib/host"
import { permissionsFor, ROLE_LABELS } from "@/lib/rbac"
import { useApi, mutate, api } from "@/lib/client/api"
import { TenantDashboardPage } from "@/components/hrms/tenant-dashboard"
import { EmployeeListPage, EmployeeDetailPage } from "@/components/hrms/tenant-employees"
import { OrgStructurePage, TeamPage, SettingsPage } from "@/components/hrms/tenant-org"
import { AttendancePage } from "@/components/hrms/tenant-attendance"
import { LeavePage } from "@/components/hrms/tenant-leave"
import { PayrollPage, PayslipViewPage } from "@/components/hrms/tenant-payroll"
import { RecruitmentPage } from "@/components/hrms/tenant-recruitment"
import { PerformancePage } from "@/components/hrms/tenant-performance"
import { AnnouncementsPage, DocumentsPage, ReportsPage, AuditLogPage, NotificationsPage } from "@/components/hrms/tenant-misc"
import { Button } from "@/components/ui/button"
import {
  LayoutDashboard, Users, Network, CalendarCheck, PlaneTakeoff, Wallet, UserSearch, Target,
  Megaphone, FolderOpen, BarChart3, Settings as SettingsIcon, ScrollText, Bell, LogOut, Menu, X, Home, Search, UserCircle,
} from "lucide-react"
import { cn } from "@/lib/utils"
import type { Permission } from "@/lib/rbac"

const NAV: Array<{ key: string; label: string; icon: typeof Users; perm: Permission; group: string }> = [
  { key: "dashboard", label: "Dashboard", icon: LayoutDashboard, perm: "dashboard:view", group: "Overview" },
  { key: "ess", label: "My workspace", icon: UserCircle, perm: "attendance:read", group: "Overview" },
  { key: "employees", label: "Employees", icon: Users, perm: "employees:read", group: "People" },
  { key: "org", label: "Organization", icon: Network, perm: "org:read", group: "People" },
  { key: "attendance", label: "Attendance", icon: CalendarCheck, perm: "attendance:read", group: "Time" },
  { key: "leave", label: "Leave", icon: PlaneTakeoff, perm: "leave:read", group: "Time" },
  { key: "payroll", label: "Payroll", icon: Wallet, perm: "payroll:read", group: "Money" },
  { key: "recruitment", label: "Recruitment", icon: UserSearch, perm: "recruitment:read", group: "Grow" },
  { key: "performance", label: "Performance", icon: Target, perm: "performance:read", group: "Grow" },
  { key: "announcements", label: "Announcements", icon: Megaphone, perm: "announcements:read", group: "Communicate" },
  { key: "documents", label: "Documents", icon: FolderOpen, perm: "documents:read", group: "Communicate" },
  { key: "reports", label: "Reports", icon: BarChart3, perm: "reports:read", group: "Insights" },
  { key: "team", label: "Workspace users", icon: SettingsIcon, perm: "team:manage", group: "Admin" },
  { key: "settings", label: "Settings", icon: SettingsIcon, perm: "settings:manage", group: "Admin" },
  { key: "audit", label: "Audit logs", icon: ScrollText, perm: "audit:read", group: "Admin" },
]

export default function TenantApp({ navigate }: { navigate: (to: string) => void }) {
  const { session, logout } = useSessionStore()
  const user = session?.user
  const tenant = session?.tenant
  const perms = useMemo(() => new Set(permissionsFor(user?.role || "EMPLOYEE")), [user?.role])

  const base = tenantHost(tenant?.slug || "")
  const readRoute = () => hostSubPath(window.location.hash, base, "dashboard")
  const [route, setRoute] = useState(() => (typeof window !== "undefined" ? readRoute() : "dashboard"))
  const [sidebarOpen, setSidebarOpen] = useState(false)
  const [notifOpen, setNotifOpen] = useState(false)

  useEffect(() => {
    const onHash = () => setRoute(readRoute())
    window.addEventListener("hashchange", onHash)
    return () => window.removeEventListener("hashchange", onHash)
  }, [base])

  const go = (r: string) => {
    window.location.hash = r === "dashboard" ? base : `${base}/${r}`
    setRoute(r)
    setSidebarOpen(false)
    setNotifOpen(false)
  }

  const { data: notifData } = useApi<{ notifications: Array<{ id: string; title: string; body: string | null; kind: string; readAt: string | null; createdAt: string }>; unread: number }>("/api/v1/tenant/notifications")
  const unread = notifData?.unread || 0

  const [pageKey, ...rest] = route.split("/")
  const param = rest.join("/")

  // EMPLOYEE role lands on ESS dashboard automatically
  const effectivePage = pageKey === "dashboard" && user?.role === "EMPLOYEE" ? "ess" : pageKey

  const visibleNav = NAV.filter((n) => perms.has(n.perm))
  const groups = [...new Set(visibleNav.map((n) => n.group))]

  const markAllRead = async () => {
    try {
      await mutate("/api/v1/tenant/notifications", "PATCH", { all: true })
      window.dispatchEvent(new HashChangeEvent("hashchange")) // cheap refresh trigger
      go(route) // re-render
    } catch { /* noop */ }
  }

  if (!user || !tenant) return null

  return (
    <div className="min-h-screen bg-stone-50 text-stone-900">
      {/* topbar */}
      <header className="sticky top-0 z-30 border-b border-stone-200 bg-white">
        <div className="flex h-14 items-center justify-between gap-3 px-4 lg:px-6">
          <div className="flex items-center gap-3">
            <button className="rounded-md p-1.5 hover:bg-stone-100 lg:hidden" onClick={() => setSidebarOpen((v) => !v)} aria-label="Toggle navigation">
              {sidebarOpen ? <X className="h-5 w-5" /> : <Menu className="h-5 w-5" />}
            </button>
            <button onClick={() => go("dashboard")} className="flex items-center gap-2.5 text-left">
              <span className="flex h-7 w-7 items-center justify-center rounded-[7px] bg-emerald-700 text-white text-xs font-bold">
                {tenant.name.slice(0, 2).toUpperCase()}
              </span>
              <div className="leading-tight">
                <p className="max-w-[180px] truncate text-sm font-semibold sm:max-w-none">{tenant.name}</p>
                <p className="text-[11px] text-stone-500">{tenant.slug}.workzenhr.in</p>
              </div>
            </button>
          </div>

          <div className="flex items-center gap-1.5">
            {/* notifications */}
            <div className="relative">
              <button className="relative rounded-md p-2 hover:bg-stone-100" onClick={() => setNotifOpen((v) => !v)} aria-label="Notifications">
                <Bell className="h-5 w-5 text-stone-600" />
                {unread > 0 && <span className="absolute -right-0.5 -top-0.5 flex h-4 min-w-4 items-center justify-center rounded-full bg-rose-600 px-1 text-[10px] font-semibold text-white">{unread}</span>}
              </button>
              {notifOpen && (
                <div className="absolute right-0 top-11 z-40 w-80 overflow-hidden rounded-lg border border-stone-200 bg-white shadow-lg">
                  <div className="flex items-center justify-between border-b border-stone-100 px-4 py-2.5">
                    <p className="text-sm font-semibold">Notifications</p>
                    {unread > 0 && <button className="text-xs font-medium text-emerald-700 hover:underline" onClick={markAllRead}>Mark all read</button>}
                  </div>
                  <ul className="max-h-80 divide-y divide-stone-100 overflow-y-auto">
                    {(notifData?.notifications || []).length === 0 && <li className="px-4 py-6 text-center text-sm text-stone-400">No notifications</li>}
                    {(notifData?.notifications || []).slice(0, 10).map((n) => (
                      <li key={n.id} className={cn("px-4 py-2.5", !n.readAt && "bg-emerald-50/40")}>
                        <p className="text-sm font-medium">{n.title}</p>
                        {n.body && <p className="mt-0.5 text-xs text-stone-500">{n.body}</p>}
                        <p className="mt-1 text-[10px] text-stone-400">{new Date(n.createdAt).toLocaleString("en-IN", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" })}</p>
                      </li>
                    ))}
                  </ul>
                  <button className="block w-full border-t border-stone-100 px-4 py-2 text-center text-xs font-medium text-stone-600 hover:bg-stone-50" onClick={() => { go("notifications") }}>
                    View all
                  </button>
                </div>
              )}
            </div>

            {/* profile */}
            <div className="flex items-center gap-2 border-l border-stone-200 pl-2">
              <div className="hidden text-right leading-tight sm:block">
                <p className="text-sm font-medium">{user.name}</p>
                <p className="text-[11px] text-stone-500">{ROLE_LABELS[user.role as keyof typeof ROLE_LABELS] || user.role}</p>
              </div>
              <Button variant="ghost" size="icon" className="h-8 w-8 text-stone-500" onClick={async () => { await logout(); navigate(hostUrl(tenantHost(tenant.slug), "/login")) }} aria-label="Log out">
                <LogOut className="h-4 w-4" />
              </Button>
            </div>
          </div>
        </div>
      </header>

      <div className="flex">
        {/* sidebar */}
        <aside className={cn(
          "fixed inset-y-14 left-0 z-20 w-56 shrink-0 overflow-y-auto border-r border-stone-200 bg-white transition-transform lg:static lg:inset-auto lg:h-[calc(100vh-56px)] lg:translate-x-0",
          sidebarOpen ? "translate-x-0" : "-translate-x-full",
        )}>
          <nav className="p-3" aria-label="HRMS navigation">
            {groups.map((g) => (
              <div key={g} className="mb-3">
                <p className="px-3 pb-1 text-[10px] font-semibold uppercase tracking-wider text-stone-500">{g}</p>
                {visibleNav.filter((n) => n.group === g).map((item) => (
                  <button
                    key={item.key}
                    onClick={() => go(item.key)}
                    className={cn(
                      "mb-0.5 flex w-full items-center gap-2.5 rounded-md px-3 py-2 text-sm transition-colors",
                      (pageKey === item.key || (pageKey === "dashboard" && item.key === "ess" && user.role === "EMPLOYEE"))
                        ? "bg-emerald-50 font-medium text-emerald-900"
                        : "text-stone-600 hover:bg-stone-100 hover:text-stone-900",
                    )}
                  >
                    <item.icon className="h-4 w-4" />
                    {item.label}
                  </button>
                ))}
              </div>
            ))}
            <div className="border-t border-stone-100 pt-2">
              <button onClick={() => navigate("/")} className="flex w-full items-center gap-2.5 rounded-md px-3 py-2 text-sm text-stone-500 hover:bg-stone-100">
                <Home className="h-4 w-4" />Marketing site
              </button>
            </div>
          </nav>
        </aside>
        {sidebarOpen && <div className="fixed inset-14 z-10 bg-black/20 lg:hidden" onClick={() => setSidebarOpen(false)} aria-hidden />}

        <main className="min-w-0 flex-1 p-4 lg:p-6">
          {effectivePage === "dashboard" && <TenantDashboardPage go={go} />}
          {effectivePage === "ess" && <EssDashboard go={go} />}
          {effectivePage === "employees" && (param
            ? <EmployeeDetailPage id={param} onBack={() => go("employees")} role={user.role} />
            : <EmployeeListPage onOpen={(id) => go(`employees/${id}`)} />)}
          {effectivePage === "org" && <OrgStructurePage />}
          {effectivePage === "attendance" && <AttendancePage />}
          {effectivePage === "leave" && <LeavePage role={user.role} employeeId={user.employeeId} />}
          {effectivePage === "payroll" && (param.startsWith("payslip/")
            ? <PayslipViewPage runId={param.split("/")[1]} payslipId={param.split("/")[2]} onBack={() => go("payroll")} role={user.role} />
            : <PayrollPage role={user.role} employeeId={user.employeeId} onOpenPayslip={(runId, pid) => go(`payroll/payslip/${runId}/${pid}`)} />)}
          {effectivePage === "recruitment" && <RecruitmentPage />}
          {effectivePage === "performance" && <PerformancePage role={user.role} employeeId={user.employeeId} />}
          {effectivePage === "announcements" && <AnnouncementsPage role={user.role} />}
          {effectivePage === "documents" && <DocumentsPage role={user.role} />}
          {effectivePage === "reports" && <ReportsPage />}
          {effectivePage === "notifications" && <NotificationsPage />}
          {effectivePage === "team" && <TeamPage currentUserId={user.id} />}
          {effectivePage === "settings" && <SettingsPage />}
          {effectivePage === "audit" && <AuditLogPage />}
        </main>
      </div>
    </div>
  )
}

// ---------------- ESS dashboard (employee self-service) ----------------
function EssDashboard({ go }: { go: (r: string) => void }) {
  const { data, loading, error, refresh } = useApi<{
    employee: { firstName: string; lastName: string; employeeCode: string; designation: { title: string } | null; department: { name: string } | null; manager: { firstName: string; lastName: string } | null; joiningDate: string; workLocation: string | null }
    todayAttendance: { checkInAt: string | null; checkOutAt: string | null; status: string } | null
    attendanceThisMonth: { present: number; absent: number; leave: number; late: number }
    balances: Array<{ id: string; entitled: number; used: number; leaveType: { name: string; code: string } }>
    leaveRequests: Array<{ id: string; startDate: string; endDate: string; days: number; status: string; leaveType: { name: string } }>
    payslips: Array<{ id: string; payrollRunId: string; netPay: number; payrollRun: { period: string; status: string } }>
    announcements: Array<{ id: string; title: string; body: string; priority: string; publishedAt: string | null }>
    upcomingHolidays: Array<{ id: string; name: string; date: string; type: string }>
    goals: Array<{ id: string; title: string; progress: number; status: string }>
  }>("/api/v1/tenant/ess")
  const [busy, setBusy] = useState(false)

  const punch = async (action: "check-in" | "check-out") => {
    setBusy(true)
    try {
      const res = await mutate<{ message: string }>("/api/v1/tenant/attendance/check-in", "POST", { action })
      toast.success(res.message)
      refresh()
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Failed")
    } finally {
      setBusy(false)
    }
  }

  if (loading) return <div className="animate-pulse space-y-4"><div className="h-24 rounded-lg bg-stone-100" /><div className="grid grid-cols-2 gap-4"><div className="h-28 rounded-lg bg-stone-100" /><div className="h-28 rounded-lg bg-stone-100" /></div></div>
  if (error || !data) return <div className="rounded-lg border border-rose-100 bg-rose-50 p-6 text-center text-sm text-rose-700">{error}</div>

  const e = data.employee
  const t = data.todayAttendance
  const clockedIn = t?.checkInAt && !t?.checkOutAt
  return (
    <div className="mx-auto max-w-5xl space-y-5">
      {/* welcome + punch card */}
      <div className="rounded-xl border border-stone-200 bg-white p-5 sm:p-6">
        <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <p className="text-xs text-stone-400">{new Date().toLocaleDateString("en-IN", { weekday: "long", day: "numeric", month: "long", year: "numeric" })}</p>
            <h1 className="mt-1 text-xl font-semibold">Hi {e.firstName} 👋</h1>
            <p className="mt-0.5 text-sm text-stone-500">{e.designation?.title || "—"} · {e.department?.name || "—"} {e.manager ? `· reports to ${e.manager.firstName} ${e.manager.lastName}` : ""}</p>
          </div>
          <div className="flex flex-col items-start gap-2 sm:items-end">
            <div className="text-sm text-stone-600">
              {t?.checkInAt ? `Checked in ${t.checkInAt}` : "Not checked in"}{t?.checkOutAt ? ` · out ${t.checkOutAt}` : clockedIn ? " · on the clock" : ""}
            </div>
            {!t?.checkInAt && <Button onClick={() => punch("check-in")} disabled={busy} className="bg-emerald-700 hover:bg-emerald-800">Check in</Button>}
            {clockedIn && <Button variant="outline" onClick={() => punch("check-out")} disabled={busy} className="border-stone-300">Check out</Button>}
            {t?.checkOutAt && <Button variant="outline" disabled className="border-stone-200 text-stone-400">Day complete</Button>}
          </div>
        </div>
      </div>

      <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
        {[
          { label: "Present (30d)", value: data.attendanceThisMonth.present },
          { label: "Late", value: data.attendanceThisMonth.late },
          { label: "On leave", value: data.attendanceThisMonth.leave },
          { label: "Absent", value: data.attendanceThisMonth.absent },
        ].map((s) => (
          <div key={s.label} className="rounded-lg border border-stone-200 bg-white p-4">
            <p className="text-xs text-stone-400">{s.label}</p>
            <p className="mt-1 text-2xl font-semibold tabular-nums">{s.value}</p>
          </div>
        ))}
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        {/* balances */}
        <div className="rounded-lg border border-stone-200 bg-white p-5">
          <div className="mb-3 flex items-center justify-between">
            <h3 className="text-sm font-semibold">Leave balances</h3>
            <button onClick={() => go("leave")} className="text-xs font-medium text-emerald-700 hover:underline">Apply for leave</button>
          </div>
          <div className="space-y-2.5">
            {data.balances.map((b) => {
              const remaining = Math.max(0, b.entitled - b.used)
              const pct = b.entitled > 0 ? Math.min(100, (b.used / b.entitled) * 100) : 0
              return (
                <div key={b.id}>
                  <div className="flex items-center justify-between text-sm"><span>{b.leaveType.name}</span><span className="tabular-nums text-stone-500">{remaining} of {b.entitled} left</span></div>
                  <div className="mt-1 h-1.5 rounded-full bg-stone-100"><div className="h-1.5 rounded-full bg-emerald-600" style={{ width: `${pct}%` }} /></div>
                </div>
              )
            })}
            {data.balances.length === 0 && <p className="text-sm text-stone-400">No balances configured yet.</p>}
          </div>
        </div>

        {/* my requests + payslips */}
        <div className="rounded-lg border border-stone-200 bg-white p-5">
          <h3 className="mb-3 text-sm font-semibold">My recent requests</h3>
          <ul className="mb-4 space-y-1.5">
            {data.leaveRequests.slice(0, 3).map((r) => (
              <li key={r.id} className="flex items-center justify-between rounded-md border border-stone-100 px-3 py-2 text-sm">
                <span>{r.leaveType.name} · {r.days}d · {r.startDate}</span>
                <StatusPill status={r.status} />
              </li>
            ))}
            {data.leaveRequests.length === 0 && <li className="text-sm text-stone-400">No requests yet</li>}
          </ul>
          <h3 className="mb-2 text-sm font-semibold">Payslips</h3>
          <ul className="space-y-1.5">
            {data.payslips.slice(0, 3).map((p) => (
              <li key={p.id}>
                <button onClick={() => go(`payroll/payslip/${p.payrollRunId}/${p.id}`)} className="flex w-full items-center justify-between rounded-md border border-stone-100 px-3 py-2 text-sm hover:bg-stone-50">
                  <span>{new Date(p.payrollRun.period + "-01").toLocaleDateString("en-IN", { month: "long", year: "numeric" })}</span>
                  <span className="font-medium tabular-nums">₹{p.netPay.toLocaleString("en-IN")}</span>
                </button>
              </li>
            ))}
            {data.payslips.length === 0 && <li className="text-sm text-stone-400">No payslips published yet</li>}
          </ul>
        </div>

        {/* announcements */}
        <div className="rounded-lg border border-stone-200 bg-white p-5">
          <h3 className="mb-3 text-sm font-semibold">Announcements</h3>
          <ul className="space-y-2.5">
            {data.announcements.map((a) => (
              <li key={a.id} className="rounded-md border border-stone-100 p-3">
                <div className="flex items-center justify-between"><p className="text-sm font-medium">{a.title}</p><StatusPill status={a.priority} /></div>
                <p className="mt-1 line-clamp-2 text-xs text-stone-500">{a.body}</p>
              </li>
            ))}
            {data.announcements.length === 0 && <li className="text-sm text-stone-400">Nothing new</li>}
          </ul>
        </div>

        {/* holidays + goals */}
        <div className="space-y-4">
          <div className="rounded-lg border border-stone-200 bg-white p-5">
            <h3 className="mb-2 text-sm font-semibold">Upcoming holidays</h3>
            <ul className="space-y-1.5">
              {data.upcomingHolidays.map((h) => (
                <li key={h.id} className="flex items-center justify-between text-sm">
                  <span>{h.name}</span>
                  <span className="text-xs text-stone-400">{new Date(h.date).toLocaleDateString("en-IN", { day: "numeric", month: "short" })}</span>
                </li>
              ))}
              {data.upcomingHolidays.length === 0 && <li className="text-sm text-stone-400">No upcoming holidays</li>}
            </ul>
          </div>
          <div className="rounded-lg border border-stone-200 bg-white p-5">
            <h3 className="mb-2 text-sm font-semibold">My goals</h3>
            <ul className="space-y-2">
              {data.goals.map((g) => (
                <li key={g.id} className="text-sm">
                  <div className="flex items-center justify-between"><span className="truncate">{g.title}</span><span className="tabular-nums text-xs text-stone-400">{g.progress}%</span></div>
                  <div className="mt-1 h-1.5 rounded-full bg-stone-100"><div className="h-1.5 rounded-full bg-teal-600" style={{ width: `${g.progress}%` }} /></div>
                </li>
              ))}
              {data.goals.length === 0 && <li className="text-sm text-stone-400">No goals assigned</li>}
            </ul>
          </div>
        </div>
      </div>
    </div>
  )
}

export function StatusPill({ status }: { status: string }) {
  const map: Record<string, string> = {
    PENDING: "bg-amber-50 text-amber-700 ring-amber-600/20", APPROVED: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
    REJECTED: "bg-rose-50 text-rose-700 ring-rose-600/20", CANCELLED: "bg-stone-100 text-stone-500 ring-stone-400/20",
    URGENT: "bg-rose-50 text-rose-700 ring-rose-600/20", HIGH: "bg-amber-50 text-amber-700 ring-amber-600/20", NORMAL: "bg-stone-100 text-stone-500 ring-stone-400/20",
  }
  return <span className={cn("inline-flex shrink-0 rounded-md px-2 py-0.5 text-xs font-medium ring-1 ring-inset", map[status] || "bg-stone-100 text-stone-600 ring-stone-400/20")}>{status.replace(/_/g, " ").toLowerCase()}</span>
}

void Search
