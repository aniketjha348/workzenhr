"use client";

// Dashboard preview — a muted band with copy on the left and a second,
// distinct product mock ("Attendance today") on the right.
import { BadgeCheck, Check } from "lucide-react";
import { cn } from "@/shared/utils/cn";
import { Reveal } from "../Reveal";
import { Benefits } from "./Benefits";

const POINTS = [
  {
    title: "Live attendance and headcount",
    detail: "See who is in, late or on leave the moment it happens — not in tomorrow's spreadsheet.",
  },
  {
    title: "One-click payroll runs",
    detail: "Draft, review and lock a full cycle in a single afternoon, with an audit trail behind every number.",
  },
  {
    title: "Approvals that reach the right manager",
    detail: "Routing follows your org chart — not a group chat that misses the weekend.",
  },
];

const CHECKINS = [
  { time: "8:56", height: "34%" },
  { time: "9:02", height: "88%" },
  { time: "9:15", height: "100%" },
  { time: "9:40", height: "72%" },
  { time: "10:05", height: "48%", late: true },
  { time: "10:30", height: "30%" },
  { time: "11:00", height: "18%" },
];

const ATTENDANCE_ROWS = [
  {
    initials: "AS",
    tint: "bg-emerald-100 text-emerald-700 dark:bg-emerald-950 dark:text-emerald-300",
    name: "Aarav Shah",
    team: "Engineering",
    meta: "Checked in 9:02",
    status: "On time",
    tintKey: "emerald",
  },
  {
    initials: "NK",
    tint: "bg-teal-100 text-teal-700 dark:bg-teal-950 dark:text-teal-300",
    name: "Neha Kulkarni",
    team: "Design",
    meta: "Checked in 10:14",
    status: "Late",
    tintKey: "amber",
  },
  {
    initials: "RD",
    tint: "bg-amber-100 text-amber-700 dark:bg-amber-950 dark:text-amber-300",
    name: "Rohan Das",
    team: "Sales",
    meta: "Approved on 12 Jan",
    status: "On leave",
    tintKey: "zinc",
  },
];

const STATUS_TINTS: Record<string, string> = {
  emerald:
    "border-emerald-200 bg-emerald-50 text-emerald-700 dark:border-emerald-900/60 dark:bg-emerald-950/60 dark:text-emerald-300",
  amber:
    "border-amber-200 bg-amber-50 text-amber-700 dark:border-amber-900/60 dark:bg-amber-950/60 dark:text-amber-300",
  zinc: "border-zinc-200 bg-zinc-100 text-zinc-600 dark:border-zinc-700 dark:bg-zinc-800 dark:text-zinc-300",
};

export function DashboardPreview() {
  return (
    <section
      id="product"
      aria-labelledby="product-heading"
      className="scroll-mt-20 border-y bg-muted/40 py-20 sm:py-24"
    >
      <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
        <div className="grid items-center gap-12 lg:grid-cols-2 lg:gap-16">
          <Reveal>
            <p className="text-xs font-semibold uppercase tracking-[0.18em] text-emerald-700 dark:text-emerald-400">
              Product
            </p>
            <h2
              id="product-heading"
              className="mt-3 text-balance text-3xl font-semibold tracking-tight sm:text-4xl"
            >
              A command center for your entire org
            </h2>
            <p className="mt-4 text-pretty text-base leading-relaxed text-muted-foreground">
              WorkZen's dashboard turns scattered spreadsheets into one live view of your
              organization — with filters, exports and approvals living right where the data lives.
            </p>
            <ul className="mt-8 space-y-5">
              {POINTS.map((point) => (
                <li key={point.title} className="flex gap-3.5">
                  <span className="mt-0.5 flex h-6 w-6 shrink-0 items-center justify-center rounded-full bg-emerald-100 text-emerald-700 dark:bg-emerald-950 dark:text-emerald-400">
                    <Check className="h-3.5 w-3.5" strokeWidth={2.5} />
                  </span>
                  <div>
                    <p className="text-sm font-semibold">{point.title}</p>
                    <p className="mt-0.5 text-sm leading-relaxed text-muted-foreground">
                      {point.detail}
                    </p>
                  </div>
                </li>
              ))}
            </ul>
          </Reveal>

          <Reveal delay={0.1}>
            <AttendancePanel />
          </Reveal>
        </div>
        <Benefits />
      </div>
    </section>
  );
}

function AttendancePanel() {
  return (
    <div className="relative">
      <div
        role="img"
        aria-label="Preview of the Attendance today panel: check-in activity by time and individual employee statuses"
        className="pointer-events-none select-none rounded-xl border bg-card p-5 shadow-lg shadow-emerald-950/5 dark:shadow-black/40 sm:p-6"
      >
        <div className="flex items-center justify-between gap-3">
          <div>
            <p className="text-sm font-semibold tracking-tight">Attendance today</p>
            <p className="text-xs text-muted-foreground">Tuesday, 14 January</p>
          </div>
          <span className="inline-flex items-center gap-1.5 rounded-full border border-emerald-200 bg-emerald-50 px-2.5 py-1 text-xs font-medium text-emerald-700 dark:border-emerald-900/60 dark:bg-emerald-950/60 dark:text-emerald-300">
            <span className="relative flex h-1.5 w-1.5">
              <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-emerald-500 opacity-60" />
              <span className="relative inline-flex h-1.5 w-1.5 rounded-full bg-emerald-500" />
            </span>
            19 of 24 present
          </span>
        </div>

        {/* Check-ins by time */}
        <div className="mt-5 rounded-lg border bg-muted/20 p-4">
          <div className="flex items-center justify-between">
            <p className="text-xs font-medium text-muted-foreground">Check-ins by time</p>
            <p className="text-xs text-muted-foreground/80">8:00 — 11:00</p>
          </div>
          <div className="mt-3 flex h-24 items-end gap-2">
            {CHECKINS.map((checkin) => (
              <div key={checkin.time} className="flex h-full flex-1 flex-col justify-end gap-1.5">
                <div
                  className={cn(
                    "w-full rounded-[3px]",
                    checkin.late
                      ? "bg-amber-400/80"
                      : "bg-emerald-500/75 dark:bg-emerald-500/60"
                  )}
                  style={{ height: checkin.height }}
                />
                <p className="text-center text-[9px] text-muted-foreground/80">{checkin.time}</p>
              </div>
            ))}
          </div>
        </div>

        {/* Individual statuses */}
        <div className="mt-5 space-y-3.5">
          {ATTENDANCE_ROWS.map((row) => (
            <div key={row.name} className="flex items-center gap-3">
              <span
                className={cn(
                  "flex h-8 w-8 shrink-0 items-center justify-center rounded-full text-xs font-semibold",
                  row.tint
                )}
              >
                {row.initials}
              </span>
              <div className="min-w-0 flex-1">
                <p className="truncate text-sm font-medium leading-tight">{row.name}</p>
                <p className="truncate text-xs text-muted-foreground">
                  {row.team} · {row.meta}
                </p>
              </div>
              <span
                className={cn(
                  "shrink-0 rounded-full border px-2.5 py-0.5 text-xs font-medium",
                  STATUS_TINTS[row.tintKey]
                )}
              >
                {row.status}
              </span>
            </div>
          ))}
        </div>
      </div>

      {/* Floating detail card for depth */}
      <div
        aria-hidden="true"
        className="absolute -bottom-6 -right-2 hidden items-center gap-3 rounded-lg border bg-card px-4 py-3 shadow-lg shadow-emerald-950/5 dark:shadow-black/50 sm:flex lg:-right-6"
      >
        <span className="flex h-8 w-8 items-center justify-center rounded-full bg-emerald-100 text-emerald-700 dark:bg-emerald-950 dark:text-emerald-400">
          <BadgeCheck className="h-4 w-4" />
        </span>
        <div>
          <p className="text-xs font-semibold">Payroll · March cycle</p>
          <p className="text-xs text-muted-foreground">Approved · 24 payslips issued</p>
        </div>
      </div>
    </div>
  );
}
