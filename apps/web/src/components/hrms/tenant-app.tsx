"use client"
// Tenant HRMS workspace - organization-scoped application shell.
// Every HRMS page module is a lazy chunk: the shell boots with only sidebar +
// chrome, and each module (employees/payroll/recruitment/...) compiles and
// downloads the first time its page is opened - keeps the workspace light
// on cold starts and under scale-out.
import { useEffect, useMemo, useState } from "react"
import dynamic from "next/dynamic"
import { useSessionStore } from "@/components/hrms/app-root"
import { tenantHost, hostUrl, hostSubPath } from "@/lib/host"
import { permissionsFor, ROLE_LABELS } from "@/lib/rbac"
import { useApi, mutate } from "@/lib/client/api"
import { Button } from "@/components/ui/button"
import { cn } from "@/lib/utils"
import type { Permission } from "@/lib/rbac"
import {
  LayoutDashboard, Users, UsersRound, Network, CalendarCheck, PlaneTakeoff, Wallet, UserSearch, Target,
  Megaphone, FolderOpen, BarChart3, Settings as SettingsIcon, ScrollText, Bell, LogOut, Menu, X, Home, UserCircle, CreditCard, Lock,
} from "lucide-react"
import { toast } from "sonner"
import { PageChunk } from "./tenant-app/page-chunk"
import { EssDashboard } from "./tenant-app/ess-dashboard"
import { PlanUpgradeNotice } from "./tenant-app/plan-gate"
import { ALL_MODULE_KEYS, MODULES, cheapestPlanWithModule, moduleForNavKey } from "@/lib/plans"

const TenantDashboardPage = dynamic(() => import("@/components/hrms/tenant-dashboard").then((m) => m.TenantDashboardPage), { ssr: false, loading: PageChunk })
const EmployeeListPage = dynamic(() => import("@/components/hrms/tenant-employees").then((m) => m.EmployeeListPage), { ssr: false, loading: PageChunk })
const EmployeeDetailPage = dynamic(() => import("@/components/hrms/tenant-employees").then((m) => m.EmployeeDetailPage), { ssr: false, loading: PageChunk })
const OrgStructurePage = dynamic(() => import("@/components/hrms/tenant-org").then((m) => m.OrgStructurePage), { ssr: false, loading: PageChunk })
const TeamPage = dynamic(() => import("@/components/hrms/tenant-org").then((m) => m.TeamPage), { ssr: false, loading: PageChunk })
const SettingsPage = dynamic(() => import("@/components/hrms/tenant-org").then((m) => m.SettingsPage), { ssr: false, loading: PageChunk })
const AttendancePage = dynamic(() => import("@/components/hrms/tenant-attendance").then((m) => m.AttendancePage), { ssr: false, loading: PageChunk })
const LeavePage = dynamic(() => import("@/components/hrms/tenant-leave").then((m) => m.LeavePage), { ssr: false, loading: PageChunk })
const PayrollPage = dynamic(() => import("@/components/hrms/tenant-payroll").then((m) => m.PayrollPage), { ssr: false, loading: PageChunk })
const PayslipViewPage = dynamic(() => import("@/components/hrms/tenant-payroll").then((m) => m.PayslipViewPage), { ssr: false, loading: PageChunk })
const RecruitmentPage = dynamic(() => import("@/components/hrms/tenant-recruitment").then((m) => m.RecruitmentPage), { ssr: false, loading: PageChunk })
const PerformancePage = dynamic(() => import("@/components/hrms/tenant-performance").then((m) => m.PerformancePage), { ssr: false, loading: PageChunk })
const AnnouncementsPage = dynamic(() => import("@/components/hrms/tenant-misc").then((m) => m.AnnouncementsPage), { ssr: false, loading: PageChunk })
const DocumentsPage = dynamic(() => import("@/components/hrms/tenant-misc").then((m) => m.DocumentsPage), { ssr: false, loading: PageChunk })
const ReportsPage = dynamic(() => import("@/components/hrms/tenant-misc").then((m) => m.ReportsPage), { ssr: false, loading: PageChunk })
const AuditLogPage = dynamic(() => import("@/components/hrms/tenant-misc").then((m) => m.AuditLogPage), { ssr: false, loading: PageChunk })
const NotificationsPage = dynamic(() => import("@/components/hrms/tenant-misc").then((m) => m.NotificationsPage), { ssr: false, loading: PageChunk })
const BillingPage = dynamic(() => import("@/components/hrms/tenant-billing").then((m) => m.BillingPage), { ssr: false, loading: PageChunk })

const NAV: Array<{ key: string; label: string; icon: typeof Users; perm: Permission; group: string }> = [
  { key: "dashboard", label: "Dashboard", icon: LayoutDashboard, perm: "dashboard:view", group: "Home" },
  { key: "ess", label: "My workspace", icon: UserCircle, perm: "attendance:read", group: "Home" },
  { key: "employees", label: "Employees", icon: Users, perm: "employees:read", group: "People" },
  { key: "org", label: "Organization", icon: Network, perm: "org:read", group: "People" },
  { key: "attendance", label: "Attendance", icon: CalendarCheck, perm: "attendance:read", group: "Time" },
  { key: "leave", label: "Leave", icon: PlaneTakeoff, perm: "leave:read", group: "Time" },
  { key: "payroll", label: "Payroll", icon: Wallet, perm: "payroll:read", group: "Payroll" },
  { key: "recruitment", label: "Recruitment", icon: UserSearch, perm: "recruitment:read", group: "Talent" },
  { key: "performance", label: "Performance", icon: Target, perm: "performance:read", group: "Talent" },
  { key: "announcements", label: "Announcements", icon: Megaphone, perm: "announcements:read", group: "Communicate" },
  { key: "documents", label: "Documents", icon: FolderOpen, perm: "documents:read", group: "Communicate" },
  { key: "reports", label: "Reports", icon: BarChart3, perm: "reports:read", group: "Reports" },
  { key: "team", label: "Workspace users", icon: UsersRound, perm: "team:manage", group: "Admin" },
  { key: "billing", label: "Subscription & Billing", icon: CreditCard, perm: "settings:manage", group: "Admin" },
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
    window.location.assign(r === "dashboard" ? `#${base}` : `#${base}/${r}`)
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

  // Plan-module gating: modules not in the tenant's plan render locked and
  // deep-linking to them shows an upgrade notice (the API enforces the same).
  const planModules = session?.plan?.modules ?? ALL_MODULE_KEYS
  const lockedModule = (navKey: string): string | null => {
    const m = moduleForNavKey(navKey)
    return m && !planModules.includes(m) ? m : null
  }
  const openLocked = (navKey: string) => {
    const m = lockedModule(navKey)
    if (!m) return false
    const mod = MODULES.find((x) => x.key === m)
    const plan = cheapestPlanWithModule(m)
    toast.info(`${mod?.name ?? "This module"} is available${plan ? ` from the ${plan.name} plan (₹${plan.priceMonthly}/employee/month)` : ""}.`, {
      action: { label: "View plans", onClick: () => go("billing") },
    })
    return true
  }

  const markAllRead = async () => {
    try {
      await mutate("/api/v1/tenant/notifications", "PATCH", { all: true })
      window.dispatchEvent(new HashChangeEvent("hashchange")) // cheap refresh trigger
      go(route) // re-render
    } catch { /* noop */ }
  }

  if (!user || !tenant) return null

  return (
    <div className="min-h-screen bg-white text-stone-900">
      {/* topbar */}
      <header className="sticky top-0 z-30 border-b border-stone-200 bg-white">
        <div className="flex h-14 items-center justify-between gap-3 px-4 lg:px-6">
          <div className="flex items-center gap-3">
            <button className="flex h-11 w-11 items-center justify-center rounded-md transition-colors hover:bg-stone-100 lg:hidden" onClick={() => setSidebarOpen((v) => !v)} aria-label="Toggle navigation" aria-expanded={sidebarOpen}>
              {sidebarOpen ? <X className="h-5 w-5 text-stone-600" /> : <Menu className="h-5 w-5 text-stone-600" />}
            </button>
            <button onClick={() => go("dashboard")} className="-mx-1.5 flex min-w-0 items-center gap-2.5 rounded-md px-1.5 py-1 text-left transition-colors hover:bg-stone-100">
              <span className="flex h-7 w-7 shrink-0 items-center justify-center rounded-md bg-emerald-700 text-xs font-bold text-white">
                {tenant.name.slice(0, 2).toUpperCase()}
              </span>
              <div className="min-w-0 max-w-[124px] leading-tight sm:max-w-none">
                <p className="truncate text-sm font-semibold tracking-tight">{tenant.name}</p>
                <p className="truncate text-[11px] text-stone-500">{tenant.slug}.workzenhr.in</p>
              </div>
            </button>
          </div>

          <div className="flex items-center gap-1.5">
            {/* notifications */}
            <div className="relative">
              <button className="relative flex h-9 w-9 max-lg:h-11 max-lg:w-11 items-center justify-center rounded-md transition-colors hover:bg-stone-100" onClick={() => setNotifOpen((v) => !v)} aria-label="Notifications" aria-expanded={notifOpen}>
                <Bell className="h-5 w-5 text-stone-600" />
                {unread > 0 && <span className="absolute -right-0.5 -top-0.5 flex h-4 min-w-4 items-center justify-center rounded-full bg-rose-600 px-1 text-[10px] font-semibold tabular-nums text-white">{unread}</span>}
              </button>
              {notifOpen && (
                <div role="dialog" aria-label="Notifications" className="absolute right-0 top-11 z-40 w-80 overflow-hidden rounded-lg border border-stone-200 bg-white shadow-md">
                  <div className="flex items-center justify-between border-b border-stone-100 px-4 py-2.5">
                    <p className="text-sm font-semibold">Notifications</p>
                    {unread > 0 && <button className="text-xs font-medium text-emerald-700 hover:underline" onClick={markAllRead}>Mark all read</button>}
                  </div>
                  <ul className="custom-scrollbar max-h-80 divide-y divide-stone-100 overflow-y-auto">
                    {(notifData?.notifications || []).length === 0 && <li className="px-4 py-6 text-center text-sm text-stone-500">No notifications</li>}
                    {(notifData?.notifications || []).slice(0, 10).map((n) => (
                      <li key={n.id} className={cn("px-4 py-2.5", !n.readAt && "bg-emerald-50/40")}>
                        <p className="text-sm font-medium">{n.title}</p>
                        {n.body && <p className="mt-0.5 text-xs text-stone-500">{n.body}</p>}
                        <p className="mt-1 text-[11px] text-stone-500">{new Date(n.createdAt).toLocaleString("en-IN", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" })}</p>
                      </li>
                    ))}
                  </ul>
                  <button className="block w-full border-t border-stone-100 px-4 py-2.5 text-center text-xs font-medium text-stone-600 transition-colors hover:bg-stone-50" onClick={() => { go("notifications") }}>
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
              <Button variant="ghost" size="icon" className="h-9 w-9 max-lg:h-11 max-lg:w-11 text-stone-500" onClick={async () => { await logout(); navigate(hostUrl(tenantHost(tenant.slug), "/login")) }} aria-label="Log out">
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
              <div key={g} className="mb-4">
                <p className="px-3 pb-1.5 text-[11px] font-medium text-stone-500">{g}</p>
                {visibleNav.filter((n) => n.group === g).map((item) => {
                  const locked = lockedModule(item.key) !== null
                  const Icon = locked ? Lock : item.icon
                  return (
                    <button
                      key={item.key}
                      onClick={() => { if (!openLocked(item.key)) go(item.key) }}
                      aria-current={(pageKey === item.key || (pageKey === "dashboard" && item.key === "ess" && user.role === "EMPLOYEE")) ? "page" : undefined}
                      className={cn(
                        "mb-0.5 flex w-full items-center gap-2.5 rounded-md px-3 py-2 text-sm transition-colors max-lg:py-3",
                        locked
                          ? "text-stone-400 hover:bg-stone-50"
                          : (pageKey === item.key || (pageKey === "dashboard" && item.key === "ess" && user.role === "EMPLOYEE"))
                            ? "bg-emerald-50 font-medium text-emerald-700"
                            : "text-stone-600 hover:bg-stone-100 hover:text-stone-900",
                      )}
                      title={locked ? "Not in your plan — click to see upgrade options" : undefined}
                    >
                      <Icon className="h-4 w-4" />
                      {item.label}
                    </button>
                  )
                })}
              </div>
            ))}
            <div className="border-t border-stone-100 pt-2">
              <button onClick={() => navigate("/")} className="flex w-full items-center gap-2.5 rounded-md px-3 py-2 text-sm text-stone-500 transition-colors hover:bg-stone-100 hover:text-stone-900 max-lg:py-3">
                <Home className="h-4 w-4" />Marketing site
              </button>
            </div>
          </nav>
        </aside>
        {sidebarOpen && <div className="fixed inset-14 z-10 bg-black/20 lg:hidden" onClick={() => setSidebarOpen(false)} aria-hidden />}

        <main className="min-w-0 flex-1 p-4 lg:p-6">
          {/* ESS payslip deep-links are never plan-gated: employees keep access
              to their own historical payslips even after a downgrade. */}
          {(effectivePage === "payroll" && param.startsWith("payslip/")) || !lockedModule(effectivePage) ? (
          <>
          {effectivePage === "dashboard" && <TenantDashboardPage go={go} />}
          {effectivePage === "ess" && <EssDashboard go={go} />}
          {effectivePage === "employees" && (param
            ? <EmployeeDetailPage id={param} onBack={() => go("employees")} role={user.role} />
            : <EmployeeListPage onOpen={(id) => go(`employees/${id}`)} />)}
          {effectivePage === "org" && <OrgStructurePage />}
          {effectivePage === "attendance" && <AttendancePage />}
          {effectivePage === "leave" && <LeavePage role={user.role} employeeId={user.employeeId ?? null} />}
          {effectivePage === "payroll" && (param.startsWith("payslip/")
            ? <PayslipViewPage runId={param.split("/")[1]} payslipId={param.split("/")[2]} onBack={() => go("payroll")} role={user.role} />
            : <PayrollPage role={user.role} employeeId={user.employeeId ?? null} onOpenPayslip={(runId, pid) => go(`payroll/payslip/${runId}/${pid}`)} />)}
          {effectivePage === "recruitment" && <RecruitmentPage />}
          {effectivePage === "performance" && <PerformancePage role={user.role} employeeId={user.employeeId ?? null} />}
          {effectivePage === "announcements" && <AnnouncementsPage role={user.role} />}
          {effectivePage === "documents" && <DocumentsPage role={user.role} />}
          {effectivePage === "reports" && <ReportsPage />}
          {effectivePage === "notifications" && <NotificationsPage />}
          {effectivePage === "team" && <TeamPage currentUserId={user.id} />}
          {effectivePage === "billing" && <BillingPage />}
          {effectivePage === "settings" && <SettingsPage />}
          {effectivePage === "audit" && <AuditLogPage />}
          </>
          ) : (
            <PlanUpgradeNotice moduleKey={lockedModule(effectivePage)!} onUpgrade={() => go("billing")} />
          )}
        </main>
      </div>
    </div>
  )
}

export { StatusPill } from "./tenant-app/status-pill"
