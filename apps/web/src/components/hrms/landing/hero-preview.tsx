import {
  CalendarDays,
  Clock,
  LayoutDashboard,
  Lock,
  Target,
  UserPlus,
  Users,
  Wallet,
} from "lucide-react"
import { LogoMark } from "@/components/hrms/logo"
import { cn } from "@/lib/utils"
import { ATTENDANCE_ROWS } from "./data-content"

export function HeroPreview() {
  const SIDEBAR_ITEMS = [
    { icon: LayoutDashboard, label: "Dashboard", active: true },
    { icon: Users, label: "Employees" },
    { icon: Clock, label: "Attendance" },
    { icon: CalendarDays, label: "Leave" },
    { icon: Wallet, label: "Payroll" },
    { icon: UserPlus, label: "Recruitment" },
    { icon: Target, label: "Performance" },
  ]

  const KPIS = [
    { label: "Headcount", value: "47", hint: "3 onboarding" },
    { label: "On-time today", value: "92%", hint: "43 of 47 present" },
    { label: "Net payroll", value: "₹18.4L", hint: "November · Ready" },
  ]

  const LINE_PATH =
    "M0 110 C 30 106 55 100 80 93 S 130 79 155 74 S 205 62 230 57 S 280 48 305 43 S 355 33 380 29 S 430 20 455 16 S 502 10 516 8"
  const AREA_PATH = `${LINE_PATH} L516 140 L0 140 Z`

  return (
    <div
      role="img"
      aria-label="Illustrative preview of WorkZen HR workspace: headcount, attendance, payroll KPIs, and sample attendance"
      className="relative overflow-hidden rounded-2xl border border-stone-200/90 bg-white text-left shadow-2xl shadow-emerald-950/15 ring-1 ring-emerald-600/10"
    >
      {/* Browser Chrome Header */}
      <div className="flex items-center gap-3 border-b border-stone-100 bg-stone-50/80 px-4 py-2.5">
        <div className="flex items-center gap-1.5">
          <span className="h-2.5 w-2.5 rounded-full bg-rose-400" />
          <span className="h-2.5 w-2.5 rounded-full bg-amber-400" />
          <span className="h-2.5 w-2.5 rounded-full bg-emerald-500" />
        </div>
        <div className="mx-auto flex w-full max-w-sm items-center justify-center gap-1.5 rounded-md border border-stone-200 bg-white px-2.5 py-1">
          <Lock className="h-3 w-3 shrink-0 text-emerald-700" />
          <span className="truncate font-mono text-[11px] text-stone-500">acme.workzenhr.in</span>
        </div>
        <div className="hidden w-10 sm:block" aria-hidden="true" />
      </div>

      {/* App Body */}
      <div className="pointer-events-none select-none bg-white">
        <div className="grid grid-cols-1 md:grid-cols-[200px_1fr]">
          {/* Mock Sidebar */}
          <div className="hidden border-r border-stone-100 bg-stone-50/40 p-3 md:block">
            <div className="mb-4 flex items-center gap-2 px-2 pt-1">
              <LogoMark className="h-6 w-6" />
              <span className="text-xs font-semibold tracking-tight text-stone-900">WorkZen HR</span>
            </div>
            <div className="space-y-0.5">
              {SIDEBAR_ITEMS.map((item) => (
                <div
                  key={item.label}
                  className={cn(
                    "flex items-center gap-2.5 rounded-md px-2.5 py-1.5 text-xs font-medium transition-colors",
                    item.active
                      ? "bg-emerald-50 text-emerald-800 font-semibold"
                      : "text-stone-600 hover:bg-stone-100"
                  )}
                >
                  <item.icon className={cn("h-3.5 w-3.5", item.active ? "text-emerald-700" : "text-stone-400")} />
                  <span>{item.label}</span>
                </div>
              ))}
            </div>
          </div>

          {/* Main Dashboard Panel */}
          <div className="p-5 sm:p-6">
            <div className="flex items-center justify-between border-b border-stone-100 pb-4">
              <div>
                <p className="text-sm font-semibold text-stone-900">Good morning, Aarav</p>
                <p className="text-xs text-stone-500">Illustrative workspace preview</p>
              </div>
              <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-50 px-2.5 py-1 text-[11px] font-medium text-emerald-800 ring-1 ring-emerald-700/20">
                <span className="h-1.5 w-1.5 rounded-full bg-emerald-700" />
                Sample screenshot
              </span>
            </div>

            {/* KPI Cards */}
            <div className="mt-4 grid grid-cols-3 gap-3">
              {KPIS.map((k) => (
                <div key={k.label} className="rounded-xl border border-stone-100 bg-stone-50/50 p-3">
                  <p className="text-[11px] font-medium text-stone-500">{k.label}</p>
                  <p className="mt-1 text-lg font-semibold tabular-nums text-stone-900 sm:text-xl">{k.value}</p>
                  <p className="mt-0.5 text-[10px] text-stone-500">{k.hint}</p>
                </div>
              ))}
            </div>

            {/* Chart + Today List */}
            <div className="mt-4 grid gap-3 lg:grid-cols-5">
              {/* SVG Area Chart */}
              <div className="rounded-xl border border-stone-100 p-3.5 lg:col-span-3">
                <div className="flex items-center justify-between">
                  <p className="text-xs font-semibold text-stone-800">Monthly Payroll & Headcount Trend</p>
                  <span className="text-[10px] text-emerald-700 font-medium">+14% YoY</span>
                </div>
                <div className="relative mt-3 h-24 w-full">
                  <svg viewBox="0 0 516 140" className="h-full w-full" preserveAspectRatio="none">
                    <defs>
                      <linearGradient id="heroGradient" x1="0" y1="0" x2="0" y2="1">
                        <stop offset="0%" stopColor="#059669" stopOpacity="0.25" />
                        <stop offset="100%" stopColor="#059669" stopOpacity="0.0" />
                      </linearGradient>
                    </defs>
                    <path d={AREA_PATH} fill="url(#heroGradient)" />
                    <path d={LINE_PATH} fill="none" stroke="#059669" strokeWidth="2.5" />
                  </svg>
                </div>
              </div>

              {/* Attendance quick list */}
              <div className="space-y-1.5 rounded-xl border border-stone-100 p-3 lg:col-span-2">
                <p className="text-xs font-semibold text-stone-800 mb-2">Today&apos;s Punches</p>
                {ATTENDANCE_ROWS.map((row) => (
                  <div key={row.name} className="flex items-center justify-between gap-2 rounded-lg border border-stone-50 bg-stone-50/30 p-2 text-xs">
                    <div className="flex min-w-0 items-center gap-2">
                      <span className={cn("flex h-6 w-6 items-center justify-center rounded-full text-[10px] font-semibold", row.tint)}>
                        {row.initials}
                      </span>
                      <div className="min-w-0">
                        <p className="truncate font-medium text-stone-900 leading-tight">{row.name}</p>
                        <p className="truncate text-[10px] text-stone-400">{row.team}</p>
                      </div>
                    </div>
                    <span className={cn("shrink-0 whitespace-nowrap rounded-full border px-2 py-0.5 text-[10px] font-medium", row.statusBadge)}>
                      {row.status}
                    </span>
                  </div>
                ))}
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  )
}
