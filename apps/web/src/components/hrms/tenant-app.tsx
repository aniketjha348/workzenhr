"use client"
// Tenant HRMS workspace - organization-scoped application shell.
// Every HRMS page module is a lazy chunk: the shell boots with only sidebar +
// chrome, and each module (employees/payroll/recruitment/...) compiles and
// downloads the first time its page is opened - keeps the workspace light
// on cold starts and under scale-out.
import { useEffect, useMemo, useRef, useState } from "react"
import dynamic from "next/dynamic"
import { useSessionStore } from "@/components/hrms/app-root"
import { tenantHost, hostUrl, hostSubPath } from "@/lib/host"
import { can, permissionsFor, ROLE_LABELS } from "@/lib/rbac"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { Button } from "@/components/ui/button"
import { cn } from "@/lib/utils"
import type { Permission } from "@/lib/rbac"
import {
  LayoutDashboard, Users, UsersRound, Network, CalendarCheck, PlaneTakeoff, Wallet, UserSearch, Target,
  Megaphone, FolderOpen, BarChart3, Settings as SettingsIcon, ScrollText, UserCircle, CreditCard, Lock, Menu,
} from "lucide-react"
import { toast } from "sonner"
import { useSidebarCollapse } from "./shell/use-sidebar-collapse"
import { PageChunk } from "./tenant-app/page-chunk"
import { EssDashboard } from "./tenant-app/ess-dashboard"
import { PlanUpgradeNotice } from "./tenant-app/plan-gate"
import { CommandPalette } from "./tenant-app/command-palette"
import { TenantTopbar } from "./tenant-app/topbar"
import { MODULES, cheapestPlanWithModule, effectiveModulesForPlan, moduleForNavKey } from "@/lib/plans"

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
  { key: "dashboard", label: "Dashboard", icon: LayoutDashboard, perm: "dashboard:view", group: "Overview" },
  { key: "ess", label: "My workspace", icon: UserCircle, perm: "attendance:read", group: "Overview" },
  { key: "employees", label: "Employees", icon: Users, perm: "employees:read", group: "People" },
  { key: "org", label: "Organization", icon: Network, perm: "org:read", group: "People" },
  { key: "team", label: "Team", icon: UsersRound, perm: "team:manage", group: "People" },
  { key: "attendance", label: "Attendance", icon: CalendarCheck, perm: "attendance:read", group: "Time" },
  { key: "leave", label: "Leave", icon: PlaneTakeoff, perm: "leave:read", group: "Time" },
  { key: "payroll", label: "Payroll", icon: Wallet, perm: "payroll:read", group: "Payroll" },
  { key: "recruitment", label: "Recruitment", icon: UserSearch, perm: "recruitment:read", group: "Talent" },
  { key: "performance", label: "Performance", icon: Target, perm: "performance:read", group: "Talent" },
  { key: "announcements", label: "Announcements", icon: Megaphone, perm: "announcements:read", group: "Company" },
  { key: "documents", label: "Documents", icon: FolderOpen, perm: "documents:read", group: "Company" },
  { key: "reports", label: "Reports", icon: BarChart3, perm: "reports:read", group: "Company" },
  { key: "audit", label: "Audit logs", icon: ScrollText, perm: "audit:read", group: "Company" },
  { key: "billing", label: "Billing", icon: CreditCard, perm: "settings:manage", group: "Admin" },
  { key: "settings", label: "Settings", icon: SettingsIcon, perm: "settings:manage", group: "Admin" },
]

const PAGE_TITLES: Record<string, string> = { notifications: "Notifications", ess: "My workspace" }

export default function TenantApp({ navigate }: { navigate: (to: string) => void }) {
  const { session, logout } = useSessionStore()
  const user = session?.user
  const tenant = session?.tenant
  const perms = useMemo(() => new Set(permissionsFor(user?.role || "EMPLOYEE")), [user?.role ?? "EMPLOYEE"])

  const base = tenantHost(tenant?.slug || "")
  const readRoute = () => hostSubPath(window.location.hash, base, "dashboard")
  const [route, setRoute] = useState(() => (typeof window !== "undefined" ? readRoute() : "dashboard"))
  const [sidebarOpen, setSidebarOpen] = useState(false)
  const { collapsed: sidebarCollapsed, toggle: toggleSidebarCollapse } = useSidebarCollapse("tenant")
  const [notifOpen, setNotifOpen] = useState(false)
  const [searchOpen, setSearchOpen] = useState(false)
  const mainRef = useRef<HTMLElement>(null)
  const sidebarRef = useRef<HTMLElement>(null)
  const sidebarToggleRef = useRef<HTMLButtonElement | null>(null)

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "k") { e.preventDefault(); setSearchOpen(true) }
      if (e.key === "Escape" && sidebarOpen) {
        setSidebarOpen(false)
        sidebarToggleRef.current?.focus()
      }
    }
    window.addEventListener("keydown", onKey)
    return () => window.removeEventListener("keydown", onKey)
  }, [sidebarOpen])

  useEffect(() => {
    if (!sidebarOpen || typeof window === "undefined") return
    const focusables = () => Array.from(
      sidebarRef.current?.querySelectorAll<HTMLElement>("button:not([disabled]), a[href], [tabindex]:not([tabindex='-1'])") || [],
    )
    focusables()[0]?.focus()
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== "Tab") return
      const items = focusables()
      if (!items.length) return
      const first = items[0]
      const last = items[items.length - 1]
      if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus() }
      else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus() }
    }
    window.addEventListener("keydown", onKey)
    return () => window.removeEventListener("keydown", onKey)
  }, [sidebarOpen])

  useEffect(() => {
    const onHash = () => queueMicrotask(() => setRoute(readRoute()))
    window.addEventListener("hashchange", onHash)
    return () => window.removeEventListener("hashchange", onHash)
  }, [base])

  const go = (r: string) => {
    // Route through the app router so a real subdomain keeps a clean pathname
    // (/employees) instead of writing a legacy virtual-host hash. The router
    // falls back to a hash only on the apex/www host.
    const path = r === "dashboard" ? "/" : `/${r}`
    navigate(path)
    setRoute(r === "dashboard" ? "dashboard" : r)
    setSidebarOpen(false)
    setNotifOpen(false)
  }

  const { data: notifData, refresh: refreshNotifs } = useApi<{ notifications: Array<{ id: string; title: string; body: string | null; kind: string; readAt: string | null; createdAt: string }>; unread: number }>("/api/v1/tenant/notifications")
  const unread = notifData?.unread || 0

  const [routePath, queryString = ""] = route.split("?")
  const [pageKey, ...rest] = routePath.split("/")
  const param = rest.join("/")
  const routeQuery = new URLSearchParams(queryString)

  // Hide self-service from accounts that have no employee record; the ESS API
  // correctly rejects them, so offering the page would only produce an error.
  // Platform feature flags can also switch surfaces off for everyone.
  const disabledNav = new Set(session?.disabledNavKeys || [])
  const visibleNav = NAV.filter((n) => perms.has(n.perm) && (n.key !== "ess" || Boolean(user?.employeeId)) && !disabledNav.has(n.key))
  const groups = [...new Set(visibleNav.map((n) => n.group))]

  // EMPLOYEE lands on self-service; anyone without dashboard access lands on
  // the first page they can actually open instead of hitting a 403.
  const canSeeDashboard = perms.has("dashboard:view")
  const requestedPage = (pageKey === "ess" && !user?.employeeId) || disabledNav.has(pageKey) ? visibleNav[0]?.key || "dashboard" : pageKey
  const effectivePage = requestedPage === "dashboard" && (user?.role === "EMPLOYEE" || !canSeeDashboard)
    ? (user?.employeeId ? "ess" : visibleNav[0]?.key || "dashboard")
    : requestedPage
  // Employees see their own payslips under the payroll permission, not payroll admin.
  const navLabel = (item: { key: string; label: string }) => (item.key === "payroll" && user?.role === "EMPLOYEE" ? "My payslips" : item.label)
  const pageTitle = PAGE_TITLES[effectivePage] || navLabel(visibleNav.find((n) => n.key === effectivePage) || { key: effectivePage, label: "Dashboard" })

  // Keep the browser tab in sync with the open module; without this every page
  // showed the login title after a client-side navigation.
  useEffect(() => {
    if (typeof document !== "undefined") document.title = `${pageTitle} - WorkZenHR`
  }, [pageTitle])

  // Plan-module gating: modules not in the tenant's plan render locked and
  // deep-linking to them shows an upgrade notice (the API enforces the same).
  // Fail closed: no/unknown subscription status or a missing plan never unlocks
  // paid modules. The session's modules list already reflects TRIALING, custom
  // plans and platform feature-flag kill switches.
  const planModules = session?.plan?.modules ?? effectiveModulesForPlan(session?.plan?.code, session?.plan?.status)
  const canManageBilling = can(user?.role || "EMPLOYEE", "settings:manage")
  const lockedModule = (navKey: string): string | null => {
    const m = moduleForNavKey(navKey)
    return m && !planModules.includes(m) ? m : null
  }
  const openLocked = (navKey: string) => {
    const m = lockedModule(navKey)
    if (!m) return false
    const mod = MODULES.find((x) => x.key === m)
    const plan = cheapestPlanWithModule(m)
    const message = `${mod?.name ?? "This module"} is available${plan ? ` from the ${plan.name} plan (₹${plan.priceMonthly}/employee/month)` : ""}.`
    if (canManageBilling) {
      toast.info(message, { action: { label: "View plans", onClick: () => go("billing") } })
    } else {
      toast.info(`${message} Ask an administrator to upgrade this workspace.`)
    }
    return true
  }

  const markAllRead = async () => {
    try {
      await mutate("/api/v1/tenant/notifications", "PATCH", { all: true })
      refreshNotifs()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Couldn't mark notifications as read")
    }
  }

  const mobileQuickKeys = user?.role === "EMPLOYEE"
    ? ["ess", "attendance", "leave", "payroll"]
    : ["dashboard", "attendance", "leave", "payroll", "employees"]
  const mobileBottomNav = mobileQuickKeys
    .map((k) => visibleNav.find((n) => n.key === k))
    .filter((n): n is NonNullable<typeof n> => Boolean(n))
    .slice(0, 4)

  if (!user || !tenant) return null

  return (
    <div className="min-h-screen bg-background text-foreground">
      <button
        type="button"
        onClick={() => mainRef.current?.focus()}
        className="sr-only focus:not-sr-only focus:fixed focus:left-4 focus:top-4 focus:z-50 focus:rounded-md focus:bg-card focus:px-3 focus:py-2 focus:text-sm focus:font-medium focus:text-foreground focus:shadow-lg focus:ring-2 focus:ring-ring"
      >
        Skip to main content
      </button>
      <TenantTopbar
        tenant={tenant}
        user={user}
        roleLabel={ROLE_LABELS[user.role as keyof typeof ROLE_LABELS] || user.role}
        unread={unread}
        notifications={notifData?.notifications || []}
        notifOpen={notifOpen}
        sidebarOpen={sidebarOpen}
        sidebarCollapsed={sidebarCollapsed}
        onToggleSidebar={(toggleRef) => { sidebarToggleRef.current = toggleRef; setSidebarOpen((v) => !v) }}
        onToggleCollapse={toggleSidebarCollapse}
        onGoDashboard={() => go("dashboard")}
        onSearch={() => setSearchOpen(true)}
        onToggleNotif={() => setNotifOpen((v) => !v)}
        onMarkAllRead={markAllRead}
        onViewNotifications={() => go("notifications")}
        onLogout={async () => { await logout(); navigate(hostUrl(tenantHost(tenant.slug), "/login")) }}
      />

      <div className="flex">
        {/* sidebar */}
        <aside ref={sidebarRef} className={cn(
          "fixed inset-y-14 left-0 z-20 w-56 shrink-0 overflow-y-auto border-r border-border bg-sidebar transition-[transform,visibility,width] lg:static lg:inset-auto lg:h-[calc(100vh-56px)] lg:translate-x-0 lg:visible",
          sidebarOpen ? "visible translate-x-0" : "invisible -translate-x-full",
          "lg:w-[248px]", !sidebarCollapsed ? "lg:w-[248px]" : "lg:w-[68px]",
        )}>
          <nav className="p-3" aria-label="HRMS navigation">
            {groups.map((g) => (
              <div key={g} className="mb-5">
                <p className={cn("px-2.5 pb-1.5 text-[10.5px] font-semibold uppercase tracking-[0.12em] text-muted-foreground/80", sidebarCollapsed && "lg:sr-only")}>{g}</p>
                {visibleNav.filter((n) => n.group === g).map((item) => {
                  const locked = lockedModule(item.key) !== null
                  const Icon = item.icon
                  const isActive = !locked && (pageKey === item.key || (pageKey === "dashboard" && item.key === "ess" && user.role === "EMPLOYEE"))
                  return (
                    <button
                      key={item.key}
                      onClick={() => { if (!openLocked(item.key)) go(item.key) }}
                      aria-current={isActive ? "page" : undefined}
                      className={cn(
                        "mb-0.5 flex w-full items-center gap-2.5 rounded-lg px-2.5 py-2 text-[13px] transition-colors max-lg:py-3",
                        sidebarCollapsed && "lg:justify-center lg:px-0",
                        locked
                          ? "text-muted-foreground/70 hover:bg-muted/60"
                          : isActive
                            ? "bg-primary/10 font-medium text-primary shadow-[inset_2px_0_0_0_var(--primary)]"
                            : "text-foreground/70 hover:bg-muted hover:text-foreground",
                      )}
                      title={sidebarCollapsed ? navLabel(item) : locked ? "Not in your plan — click to see upgrade options" : undefined}
                    >
                      <Icon className="h-4 w-4 shrink-0" aria-hidden />
                      <span className={cn("min-w-0 flex-1 truncate text-left", sidebarCollapsed && "lg:sr-only")}>{navLabel(item)}</span>
                      {locked && <Lock className={cn("h-3.5 w-3.5 shrink-0 opacity-60", sidebarCollapsed && "lg:hidden")} aria-hidden />}
                    </button>
                  )
                })}
              </div>
            ))}
          </nav>
        </aside>
        {sidebarOpen && <div className="fixed inset-14 z-10 bg-black/20 lg:hidden" onClick={() => setSidebarOpen(false)} aria-hidden />}

        <main ref={mainRef} id="main-content" className="mx-auto min-w-0 w-full max-w-[1440px] flex-1 px-4 pb-20 pt-4 lg:px-8 lg:pb-8 lg:pt-6" tabIndex={-1}>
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
          {effectivePage === "leave" && <LeavePage role={user.role} employeeId={user.employeeId ?? null} initialStatus={routeQuery.get("status")} focusId={param || undefined} />}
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
            <PlanUpgradeNotice moduleKey={lockedModule(effectivePage)!} canUpgrade={canManageBilling} onUpgrade={() => go("billing")} />
          )}
        </main>
      </div>

      <CommandPalette
        open={searchOpen}
        onClose={() => setSearchOpen(false)}
        items={visibleNav.filter((n) => !lockedModule(n.key)).map((n) => ({ key: n.key, label: navLabel(n), group: n.group, icon: n.icon }))}
        canSearchEmployees={perms.has("employees:read")}
        onSelect={(key) => go(key)}
      />

      {/* Mobile bottom navigation bar (web on phone) */}
      <nav
        aria-label="Mobile quick navigation"
        className="fixed inset-x-0 bottom-0 z-30 flex h-16 items-center justify-around border-t border-border bg-card/95 px-1 backdrop-blur-md lg:hidden"
      >
        {mobileBottomNav.map((item) => {
          const locked = lockedModule(item.key) !== null
          const Icon = item.icon
          const isActive = !locked && (effectivePage === item.key || (pageKey === "dashboard" && item.key === "ess" && user.role === "EMPLOYEE"))
          const shortLabel = item.key === "ess" ? "Home" : item.key === "payroll" && user.role === "EMPLOYEE" ? "Payslips" : item.label
          return (
            <button
              key={item.key}
              type="button"
              onClick={() => { if (!openLocked(item.key)) go(item.key) }}
              aria-current={isActive ? "page" : undefined}
              className={cn(
                "flex min-w-0 flex-1 flex-col items-center justify-center gap-0.5 rounded-md py-1.5 text-[11px] font-medium transition-colors",
                locked
                  ? "text-muted-foreground/60"
                  : isActive
                    ? "text-primary"
                    : "text-muted-foreground hover:text-foreground",
              )}
            >
              <span className="relative">
                <Icon className="h-5 w-5" aria-hidden />
                {locked && <Lock className="absolute -right-1.5 -top-1 h-2.5 w-2.5" aria-hidden />}
              </span>
              <span className="truncate">{shortLabel}</span>
            </button>
          )
        })}
        <button
          type="button"
          onClick={() => setSidebarOpen((v) => !v)}
          aria-expanded={sidebarOpen}
          className={cn(
            "flex min-w-0 flex-1 flex-col items-center justify-center gap-0.5 rounded-md py-1.5 text-[11px] font-medium transition-colors",
            sidebarOpen ? "text-primary" : "text-muted-foreground hover:text-foreground",
          )}
        >
          <Menu className="h-5 w-5" aria-hidden />
          <span>More</span>
        </button>
      </nav>
    </div>
  )
}

