"use client"
// Platform administration surface - SaaS owner control panel.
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
  Menu, X, LogOut, Plus, Inbox,
} from "lucide-react"
import { cn } from "@/lib/utils"
import { ADMIN_HOST, hostUrl, hostSubPath } from "@/lib/host"
import { Bar, BarChart, CartesianGrid, LabelList, ResponsiveContainer, Tooltip as ChartTooltip, XAxis, YAxis } from "recharts"

import { PageChunk } from "@/components/hrms/platform-app/page-chunk"
import { OverviewPage } from "@/components/hrms/platform-app/overview-page"

const TenantListPage = dynamic(() => import("@/components/hrms/platform-tenants").then((m) => m.TenantListPage), { ssr: false, loading: PageChunk })
const TenantDetailPage = dynamic(() => import("@/components/hrms/platform-tenants").then((m) => m.TenantDetailPage), { ssr: false, loading: PageChunk })
const SubscriptionsPage = dynamic(() => import("@/components/hrms/platform-billing").then((m) => m.SubscriptionsPage), { ssr: false, loading: PageChunk })
const PlansPage = dynamic(() => import("@/components/hrms/platform-billing").then((m) => m.PlansPage), { ssr: false, loading: PageChunk })
const PaymentsPage = dynamic(() => import("@/components/hrms/platform-billing").then((m) => m.PaymentsPage), { ssr: false, loading: PageChunk })
const PlatformUsersPage = dynamic(() => import("@/components/hrms/platform-admin").then((m) => m.PlatformUsersPage), { ssr: false, loading: PageChunk })
const AuditLogsPage = dynamic(() => import("@/components/hrms/platform-admin").then((m) => m.AuditLogsPage), { ssr: false, loading: PageChunk })
const PlatformSettingsPage = dynamic(() => import("@/components/hrms/platform-admin").then((m) => m.PlatformSettingsPage), { ssr: false, loading: PageChunk })
const MonitoringPage = dynamic(() => import("@/components/hrms/platform-admin").then((m) => m.MonitoringPage), { ssr: false, loading: PageChunk })
const LeadsPage = dynamic(() => import("@/components/hrms/platform-leads").then((m) => m.LeadsPage), { ssr: false, loading: PageChunk })

// Grouped nav — Dashboard / Customers / Billing / Platform — keeps 9 routes scannable.
const NAV_GROUPS = [
  { label: null, items: [{ key: "dashboard", label: "Dashboard", icon: LayoutDashboard }] },
  { label: "Customers", items: [
    { key: "tenants", label: "Organizations", icon: Building2 },
    { key: "leads", label: "Demo Leads", icon: Inbox },
  ] },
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
    <div className="min-h-screen bg-white text-stone-900">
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
                  <p className="mb-1 px-3 text-[11px] font-medium text-stone-500">{group.label}</p>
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
            <p className="text-[11px] font-medium text-stone-500">Signed in as</p>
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
          {pageKey === "leads" && <LeadsPage />}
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
