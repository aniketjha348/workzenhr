"use client";

// Product features — a refined bento grid covering all eight WorkZen modules.
import {
  BarChart3,
  CalendarDays,
  Clock,
  Target,
  UserPlus,
  UserRound,
  Users,
  Wallet,
  type LucideIcon,
} from "lucide-react";
import { cn } from "@/shared/utils/cn";
import { Reveal, SectionHeading } from "../Reveal";

interface Feature {
  icon: LucideIcon;
  title: string;
  description: string;
  span?: string;
  illustration?: "employees" | "payroll" | "analytics";
}

const FEATURES: Feature[] = [
  {
    icon: Users,
    title: "Employee Management",
    description:
      "One structured record per person — documents, history, reporting lines and role changes — kept audit-clean as your org grows.",
    span: "lg:col-span-2",
    illustration: "employees",
  },
  {
    icon: Clock,
    title: "Attendance",
    description:
      "Shifts, check-ins and regularisation in a single view, with anomalies flagged before they become disputes.",
  },
  {
    icon: CalendarDays,
    title: "Leave Management",
    description:
      "Policies, balances and approval chains that route themselves — carry-forward and encashment included.",
  },
  {
    icon: Wallet,
    title: "Payroll",
    description:
      "Run payroll in minutes with versioned PF, ESI, PT and TDS rules, itemised payslips and a clean approval trail.",
    span: "lg:col-span-2",
    illustration: "payroll",
  },
  {
    icon: UserPlus,
    title: "Recruitment",
    description:
      "A calm pipeline from requisition to offer — scorecards, interview panels and candidate email in one thread.",
  },
  {
    icon: Target,
    title: "Performance",
    description:
      "Review cycles, goals and continuous feedback that managers actually enjoy running.",
  },
  {
    icon: UserRound,
    title: "Employee Self-Service",
    description:
      "Employees request leave, download payslips and update their own details — no tickets to HR.",
  },
  {
    icon: BarChart3,
    title: "Analytics",
    description:
      "Headcount, attrition, attendance and payroll-cost trends in live dashboards leadership will actually open.",
    span: "lg:col-span-3",
    illustration: "analytics",
  },
];

export function Features() {
  return (
    <section
      id="features"
      aria-labelledby="features-heading"
      className="scroll-mt-20 py-20 sm:py-24"
    >
      <div className="mx-auto max-w-6xl px-4 sm:px-6 lg:px-8">
        <SectionHeading
          id="features-heading"
          eyebrow="Product"
          title="Every module your people team needs"
          description="Eight integrated modules replace the spreadsheet sprawl — all sharing a single employee record, so you enter data once and it is correct everywhere."
        />

        <div className="mt-12 grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {FEATURES.map((feature, i) => (
            <Reveal
              key={feature.title}
              delay={Math.min(i * 0.05, 0.25)}
              className={cn("h-full", feature.span)}
            >
              <article className="group flex h-full flex-col rounded-xl border bg-card p-6 shadow-sm transition-[transform,border-color,box-shadow] duration-300 hover:-translate-y-0.5 hover:border-emerald-200 hover:shadow-md dark:hover:border-emerald-900/60">
                <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-primary/10 text-primary ring-1 ring-inset ring-black/[0.04] transition-transform duration-200 group-hover:scale-105 dark:ring-white/[0.06]">
                  <feature.icon className="h-5 w-5" aria-hidden="true" />
                </div>
                <h3 className="mt-4 text-base font-semibold tracking-tight">{feature.title}</h3>
                <p className="mt-1.5 text-sm leading-relaxed text-muted-foreground">
                  {feature.description}
                </p>
                {feature.illustration === "employees" && <EmployeeIllustration />}
                {feature.illustration === "payroll" && <PayrollIllustration />}
                {feature.illustration === "analytics" && <AnalyticsIllustration />}
              </article>
            </Reveal>
          ))}
        </div>
      </div>
    </section>
  );
}

function EmployeeIllustration() {
  const stats: [string, string][] = [
    ["248", "Headcount"],
    ["18", "Onboarding"],
    ["7", "Probation"],
  ];
  return (
    <div aria-hidden="true" className="mt-6 grid grid-cols-3 gap-3 rounded-lg border bg-muted/30 p-4">
      {stats.map(([value, label]) => (
        <div key={label}>
          <p className="text-xl font-semibold tabular-nums tracking-tight">{value}</p>
          <p className="mt-0.5 text-xs text-muted-foreground">{label}</p>
        </div>
      ))}
    </div>
  );
}

function PayrollIllustration() {
  const rows = [
    { label: "Gross earnings", value: "₹12.4 L", width: "100%", emphasis: true },
    { label: "Deductions · PF, ESI, TDS", value: "₹2.6 L", width: "21%", emphasis: false },
    { label: "Net pay", value: "₹9.8 L", width: "79%", emphasis: true },
  ];
  return (
    <div aria-hidden="true" className="mt-6 space-y-3 rounded-lg border bg-muted/30 p-4">
      {rows.map((row) => (
        <div key={row.label}>
          <div className="flex items-center justify-between text-xs">
            <span className="text-muted-foreground">{row.label}</span>
            <span className="font-medium tabular-nums">{row.value}</span>
          </div>
          <div className="mt-1.5 h-1.5 overflow-hidden rounded-full bg-zinc-200/70 dark:bg-zinc-800">
            <div
              className={cn(
                "h-full rounded-full",
                row.emphasis
                  ? "bg-emerald-600 dark:bg-emerald-500"
                  : "bg-teal-500/70 dark:bg-teal-400/70"
              )}
              style={{ width: row.width }}
            />
          </div>
        </div>
      ))}
    </div>
  );
}

function AnalyticsIllustration() {
  const bars = [38, 52, 44, 66, 58, 74, 62, 84, 70, 92, 80, 100];
  const stats: [string, string][] = [
    ["3.2%", "Attrition"],
    ["88%", "Offer acceptance"],
    ["2.8 yrs", "Avg tenure"],
  ];
  return (
    <div
      aria-hidden="true"
      className="mt-6 flex flex-col gap-5 rounded-lg border bg-muted/30 p-4 sm:flex-row sm:items-center"
    >
      <div className="grid shrink-0 grid-cols-3 gap-6 sm:w-60">
        {stats.map(([value, label]) => (
          <div key={label}>
            <p className="text-base font-semibold tabular-nums tracking-tight">{value}</p>
            <p className="mt-0.5 text-xs text-muted-foreground">{label}</p>
          </div>
        ))}
      </div>
      <div className="flex h-20 flex-1 items-end gap-1.5 sm:h-24">
        {bars.map((height, i) => (
          <div
            key={i}
            className={cn(
              "flex-1 rounded-[3px]",
              i === bars.length - 1
                ? "bg-emerald-600 dark:bg-emerald-500"
                : "bg-emerald-600/35 dark:bg-emerald-500/35"
            )}
            style={{ height: `${height}%` }}
          />
        ))}
      </div>
    </div>
  );
}
