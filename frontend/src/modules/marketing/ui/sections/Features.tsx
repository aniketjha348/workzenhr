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

type FeatureTone = "primary" | "info" | "success" | "warning" | "chart" | "danger";

interface Feature {
  icon: LucideIcon;
  title: string;
  description: string;
  tone: FeatureTone;
  span?: string;
  illustration?: "employees" | "payroll" | "analytics";
}

// ERP feature cards pair each module with a tinted icon chip; tones stay on
// semantic tokens so dark mode and tenant branding follow along.
const TONE_STYLES: Record<FeatureTone, { chip: string; icon: string }> = {
  primary: { chip: "bg-primary/10", icon: "text-primary-strong" },
  info: { chip: "bg-info/10", icon: "text-info" },
  success: { chip: "bg-success/10", icon: "text-success" },
  warning: { chip: "bg-warning/10", icon: "text-warning-foreground dark:text-warning" },
  chart: { chip: "bg-chart-5/10", icon: "text-chart-5" },
  danger: { chip: "bg-danger/10", icon: "text-danger" },
};

const FEATURES: Feature[] = [
  {
    icon: Users,
    title: "Employee Management",
    description:
      "One structured record per person — documents, history, reporting lines and role changes — kept audit-clean as your org grows.",
    tone: "primary",
    span: "lg:col-span-2",
    illustration: "employees",
  },
  {
    icon: Clock,
    title: "Attendance",
    description:
      "Shifts, check-ins and regularisation in a single view, with anomalies flagged before they become disputes.",
    tone: "info",
  },
  {
    icon: CalendarDays,
    title: "Leave Management",
    description:
      "Policies, balances and approval chains that route themselves — carry-forward and encashment included.",
    tone: "success",
  },
  {
    icon: Wallet,
    title: "Payroll",
    description:
      "Run payroll in minutes with versioned PF, ESI, PT and TDS rules, itemised payslips and a clean approval trail.",
    tone: "chart",
    span: "lg:col-span-2",
    illustration: "payroll",
  },
  {
    icon: UserPlus,
    title: "Recruitment",
    description:
      "Streamlined hiring from requisition to offer: scorecards, interview panels, and candidate communication in one shared thread.",
    tone: "warning",
  },
  {
    icon: Target,
    title: "Performance",
    description:
      "Review cycles, goals and continuous feedback that managers actually enjoy running.",
    tone: "danger",
  },
  {
    icon: UserRound,
    title: "Employee Self-Service",
    description:
      "Employees request leave, download payslips and update their own details — no tickets to HR.",
    tone: "primary",
  },
  {
    icon: BarChart3,
    title: "Analytics",
    description:
      "Headcount, attrition, attendance, and payroll-cost trends in live dashboards built for executive decisions.",
    tone: "info",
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

        <div className="mt-12 grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {FEATURES.map((feature, i) => {
            const tone = TONE_STYLES[feature.tone];
            return (
              <Reveal
                key={feature.title}
                delay={Math.min(i * 0.05, 0.25)}
                className={cn("h-full", feature.span)}
              >
                <article className="group flex h-full flex-col rounded-xl border bg-card p-6 shadow-sm transition-[transform,border-color,box-shadow] duration-300 hover:-translate-y-0.5 hover:border-primary/30 hover:shadow-md">
                  <div
                    className={cn(
                      "flex h-14 w-14 items-center justify-center rounded-2xl transition-transform duration-300 group-hover:scale-110",
                      tone.chip,
                    )}
                  >
                    <feature.icon className={cn("h-7 w-7", tone.icon)} aria-hidden="true" />
                  </div>
                  <h3 className="mt-5 text-lg font-semibold tracking-tight">{feature.title}</h3>
                  <p className="mt-1.5 text-sm leading-relaxed text-muted-foreground">
                    {feature.description}
                  </p>
                  {feature.illustration === "employees" && <EmployeeIllustration />}
                  {feature.illustration === "payroll" && <PayrollIllustration />}
                  {feature.illustration === "analytics" && <AnalyticsIllustration />}
                </article>
              </Reveal>
            );
          })}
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
          <div className="mt-1.5 h-1.5 overflow-hidden rounded-full bg-muted">
            <div
              className={cn(
                "h-full rounded-full",
                row.emphasis
                  ? "bg-primary"
                  : "bg-chart-2/70"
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
      <div className="grid shrink-0 grid-cols-3 gap-3 sm:w-60 sm:gap-6">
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
                ? "bg-primary"
                : "bg-primary/35"
            )}
            style={{ height: `${height}%` }}
          />
        ))}
      </div>
    </div>
  );
}
