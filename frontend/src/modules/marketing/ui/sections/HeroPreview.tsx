"use client";

// The hero centerpiece: a hand-crafted, CSS/SVG mock of the WorkZen HR
// workspace rendered inside a browser window. It is purely decorative —
// pointer events are disabled and the subtree is exposed to assistive
// technology as a single labelled image.
import { motion } from "framer-motion";
import {
  Bell,
  Briefcase,
  CalendarDays,
  Clock,
  LayoutDashboard,
  Lock,
  Plane,
  Search,
  Target,
  UserCheck,
  UserPlus,
  Users,
  Wallet,
  type LucideIcon,
} from "lucide-react";
import { cn } from "@/shared/utils/cn";

const EASE: [number, number, number, number] = [0.21, 0.47, 0.32, 0.98];

const SIDEBAR_ITEMS: { icon: LucideIcon; label: string; active?: boolean }[] = [
  { icon: LayoutDashboard, label: "Dashboard", active: true },
  { icon: Users, label: "Employees" },
  { icon: Clock, label: "Attendance" },
  { icon: CalendarDays, label: "Leave" },
  { icon: Wallet, label: "Payroll" },
  { icon: UserPlus, label: "Recruitment" },
  { icon: Target, label: "Performance" },
];

const STATS: { icon: LucideIcon; label: string; value: string; hint: string }[] = [
  { icon: Users, label: "Employees", value: "24", hint: "2 onboarding" },
  { icon: UserCheck, label: "Present", value: "19", hint: "79% today" },
  { icon: Plane, label: "On leave", value: "3", hint: "2 planned" },
  { icon: Briefcase, label: "Open roles", value: "4", hint: "17 candidates" },
];

const LEAVE_ROWS = [
  {
    initials: "AS",
    tint: "bg-emerald-100 text-emerald-700 dark:bg-emerald-950 dark:text-emerald-300",
    name: "Aarav Shah",
    detail: "Casual leave · Today – Tomorrow",
    status: "Pending",
    statusClass:
      "border-amber-200 bg-amber-50 text-amber-700 dark:border-amber-900/60 dark:bg-amber-950/60 dark:text-amber-300",
  },
  {
    initials: "MI",
    tint: "bg-teal-100 text-teal-700 dark:bg-teal-950 dark:text-teal-300",
    name: "Meera Iyer",
    detail: "Sick leave · 16 Jan",
    status: "Approved",
    statusClass:
      "border-emerald-200 bg-emerald-50 text-emerald-700 dark:border-emerald-900/60 dark:bg-emerald-950/60 dark:text-emerald-300",
  },
  {
    initials: "RD",
    tint: "bg-amber-100 text-amber-700 dark:bg-amber-950 dark:text-amber-300",
    name: "Rohan Das",
    detail: "Earned leave · 20 – 22 Jan",
    status: "Pending",
    statusClass:
      "border-amber-200 bg-amber-50 text-amber-700 dark:border-amber-900/60 dark:bg-amber-950/60 dark:text-amber-300",
  },
];

// Smooth area-chart silhouette (hand-drawn cubic path over a 520×140 viewBox).
const LINE_PATH =
  "M0 110 C 30 106 55 100 80 93 S 130 79 155 74 S 205 62 230 57 S 280 48 305 43 S 355 33 380 29 S 430 20 455 16 S 502 10 516 8";
const AREA_PATH = `${LINE_PATH} L516 140 L0 140 Z`;

export function HeroPreview() {
  return (
    <motion.div
      initial={{ opacity: 0, y: 28 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.7, delay: 0.4, ease: EASE }}
      className="relative mx-auto mt-14 w-full max-w-5xl sm:mt-16"
    >
      {/* Soft depth beneath the window. */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute -inset-x-6 bottom-0 top-10 rounded-[2rem] bg-emerald-950/[0.045] blur-2xl dark:bg-black/30"
      />

      <div
        role="img"
        aria-label="Preview of the WorkZen HR workspace: a dashboard with headcount, attendance, a growth chart and pending leave requests"
        className="relative overflow-hidden rounded-xl border border-border bg-card shadow-lg shadow-emerald-950/5 dark:shadow-black/40"
      >
        {/* Browser chrome */}
        <div className="flex items-center gap-3 border-b bg-muted/40 px-4 py-2.5">
          <div className="flex items-center gap-1.5">
            <span className="h-2.5 w-2.5 rounded-full bg-rose-400/80" />
            <span className="h-2.5 w-2.5 rounded-full bg-amber-400/80" />
            <span className="h-2.5 w-2.5 rounded-full bg-emerald-500/80" />
          </div>
          <div className="mx-auto flex w-full max-w-sm items-center justify-center gap-1.5 rounded-md border bg-background px-2.5 py-1">
            <Lock className="h-3 w-3 shrink-0 text-emerald-600 dark:text-emerald-400" />
            <span className="truncate font-mono text-xs text-muted-foreground">
              acme.workzenhr.example
            </span>
          </div>
          <div className="hidden w-10 sm:block" aria-hidden="true" />
        </div>

        {/* App body (decorative) */}
        <div className="pointer-events-none select-none bg-background text-left">
          <div className="flex">
            {/* Slim sidebar */}
            <aside className="hidden w-44 shrink-0 flex-col border-r bg-zinc-50/70 dark:bg-zinc-900/30 md:flex">
              <div className="flex items-center gap-2 border-b px-4 py-3">
                <span className="flex h-5 w-5 items-center justify-center rounded-md bg-primary text-[9px] font-bold text-primary-foreground">
                  M
                </span>
                <span className="text-xs font-semibold tracking-tight">Acme Inc</span>
              </div>
              <nav className="flex flex-col gap-0.5 p-2.5" aria-hidden="true">
                {SIDEBAR_ITEMS.map((navItem) => (
                  <span
                    key={navItem.label}
                    className={cn(
                      "flex items-center gap-2 rounded-md px-2.5 py-[7px] text-xs font-medium",
                      navItem.active
                        ? "bg-emerald-50 text-emerald-800 dark:bg-emerald-950/70 dark:text-emerald-300"
                        : "text-zinc-500 dark:text-zinc-400"
                    )}
                  >
                    <navItem.icon className="h-3.5 w-3.5" strokeWidth={2} />
                    {navItem.label}
                  </span>
                ))}
              </nav>
              <div className="mt-auto border-t p-2.5">
                <div className="rounded-md border bg-background p-2.5">
                  <p className="text-[9px] font-medium text-zinc-600 dark:text-zinc-300">
                    Seats · 18 of 30 used
                  </p>
                  <div className="mt-1.5 h-1 rounded-full bg-zinc-100 dark:bg-zinc-800">
                    <div className="h-full w-2/3 rounded-full bg-emerald-500" />
                  </div>
                </div>
              </div>
            </aside>

            {/* Main panel */}
            <div className="min-w-0 flex-1">
              {/* App header */}
              <div className="flex items-center justify-between gap-3 border-b px-4 py-3 sm:px-5">
                <div className="min-w-0">
                  <p className="truncate text-[13px] font-semibold tracking-tight sm:text-sm">
                    Good morning, Priya
                  </p>
                  <p className="truncate text-xs text-muted-foreground sm:text-xs">
                    Tuesday, 14 January · HR Admin
                  </p>
                </div>
                <div className="flex shrink-0 items-center gap-2.5">
                  <span className="hidden items-center gap-1.5 rounded-md border bg-muted/40 px-2.5 py-1.5 text-xs text-muted-foreground sm:flex">
                    <Search className="h-3 w-3" />
                    Search
                    <kbd className="rounded border bg-background px-1 font-mono text-[9px]">⌘K</kbd>
                  </span>
                  <span className="relative">
                    <Bell className="h-3.5 w-3.5 text-zinc-400" />
                    <span className="absolute -right-0.5 -top-0.5 h-1.5 w-1.5 rounded-full bg-emerald-500" />
                  </span>
                  <span className="flex h-6 w-6 items-center justify-center rounded-full bg-emerald-600 text-[9px] font-semibold text-white dark:bg-emerald-500 dark:text-emerald-950">
                    PS
                  </span>
                </div>
              </div>

              {/* Dashboard content */}
              <div className="space-y-3 p-4 sm:p-5">
                {/* Stat chips */}
                <div className="grid grid-cols-2 gap-2.5 lg:grid-cols-4">
                  {STATS.map((stat) => (
                    <div key={stat.label} className="rounded-lg border bg-card p-2.5 sm:p-3">
                      <div className="flex items-center justify-between gap-2">
                        <p className="text-xs font-medium text-muted-foreground">{stat.label}</p>
                        <stat.icon className="h-3.5 w-3.5 text-emerald-600 dark:text-emerald-400" />
                      </div>
                      <p className="mt-1 text-lg font-semibold tabular-nums tracking-tight">
                        {stat.value}
                      </p>
                      <p className="text-[9px] text-muted-foreground/80">{stat.hint}</p>
                    </div>
                  ))}
                </div>

                {/* Chart + leave requests */}
                <div className="grid gap-3 lg:grid-cols-5">
                  <div className="rounded-lg border p-3.5 lg:col-span-3">
                    <div className="flex items-center justify-between gap-2">
                      <p className="text-xs font-medium">Headcount growth</p>
                      <span className="rounded-full border px-2 py-0.5 text-[9px] text-muted-foreground">
                        Last 12 months
                      </span>
                    </div>
                    <svg
                      viewBox="0 0 520 140"
                      className="mt-3 aspect-[520/140] w-full"
                      aria-hidden="true"
                    >
                      <defs>
                        <linearGradient id="workzen-hero-area" x1="0" y1="0" x2="0" y2="1">
                          <stop offset="0%" stopColor="#059669" stopOpacity="0.16" />
                          <stop offset="100%" stopColor="#059669" stopOpacity="0" />
                        </linearGradient>
                      </defs>
                      {[30, 65, 100].map((y) => (
                        <line
                          key={y}
                          x1="0"
                          x2="520"
                          y1={y}
                          y2={y}
                          stroke="currentColor"
                          className="text-zinc-200 dark:text-zinc-800"
                          strokeDasharray="3 5"
                          strokeWidth="1"
                        />
                      ))}
                      <path d={AREA_PATH} fill="url(#workzen-hero-area)" />
                      <path
                        d={LINE_PATH}
                        fill="none"
                        stroke="currentColor"
                        className="text-emerald-600 dark:text-emerald-400"
                        strokeWidth="2"
                        strokeLinecap="round"
                      />
                      <circle
                        cx="516"
                        cy="8"
                        r="4"
                        className="fill-background stroke-emerald-600 dark:stroke-emerald-400"
                        strokeWidth="2.5"
                      />
                    </svg>
                  </div>

                  <div className="rounded-lg border p-3.5 lg:col-span-2">
                    <div className="flex items-center justify-between gap-2">
                      <p className="text-xs font-medium">Leave requests</p>
                      <span className="rounded-full border border-amber-200 bg-amber-50 px-2 py-0.5 text-[9px] font-medium text-amber-700 dark:border-amber-900/60 dark:bg-amber-950/60 dark:text-amber-300">
                        3 pending
                      </span>
                    </div>
                    <div className="mt-3 space-y-2.5">
                      {LEAVE_ROWS.map((row) => (
                        <div key={row.name} className="flex items-center gap-2.5">
                          <span
                            className={cn(
                              "flex h-6 w-6 shrink-0 items-center justify-center rounded-full text-[8px] font-semibold",
                              row.tint
                            )}
                          >
                            {row.initials}
                          </span>
                          <div className="min-w-0 flex-1">
                            <p className="truncate text-xs font-medium leading-tight">
                              {row.name}
                            </p>
                            <p className="truncate text-[9px] text-muted-foreground">{row.detail}</p>
                          </div>
                          <span
                            className={cn(
                              "shrink-0 rounded-full border px-2 py-0.5 text-[9px] font-medium",
                              row.statusClass
                            )}
                          >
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
        </div>
      </div>
    </motion.div>
  );
}
