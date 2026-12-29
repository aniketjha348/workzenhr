"use client";

// ERP-style UI kit showcase: every shared component family in one page so
// the design roll-out can be reviewed in-app (#/app/ui-kit). Live appearance
// controls at the top switch theme, palette, typography, density, radius and
// sidebar style for the whole workspace.

import { useId, useState } from "react";
import {
  AlertTriangle,
  CheckCircle2,
  Clock,
  LayoutDashboard,
  Palette,
  ShieldCheck,
  Users,
  Wallet,
} from "lucide-react";
import { PageHeader } from "@/components/shared/PageHeader";
import { AppearanceControls } from "@/components/shared/AppearanceControls";
import { Segmented, SegmentedTabPanel, SegmentedTabs } from "@/components/shared/SegmentedTabs";
import { MetricCard } from "@/components/shared/MetricCard";
import { StatsCard } from "@/components/shared/StatsCard";
import { StatProgressCard } from "@/components/shared/StatProgressCard";
import { ModuleDashboardCard } from "@/components/shared/ModuleDashboardCard";
import { QuickActionCard } from "@/components/shared/QuickActionCard";
import { ProgressRing } from "@/components/shared/ProgressRing";
import { AttendanceStatusBadge } from "@/components/shared/AttendanceStatusBadge";
import { AttendanceStatsGrid } from "@/components/shared/AttendanceStatsGrid";
import { AttendanceDateNavigator } from "@/components/shared/AttendanceDateNavigator";
import { CalendarHeatmap, type CalendarHeatmapDay } from "@/components/shared/CalendarHeatmap";
import { TimetableGrid } from "@/components/shared/TimetableGrid";
import { ReadOnlyOverlay } from "@/components/shared/ReadOnlyOverlay";
import { PlanCard } from "@/components/shared/PlanCard";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";

const TABS = [
  { key: "overview", label: "Overview" },
  { key: "data", label: "Data display" },
  { key: "forms", label: "Forms & feedback" },
] as const;

function buildHeatmap(): CalendarHeatmapDay[] {
  const days: CalendarHeatmapDay[] = [];
  const now = new Date();
  for (let i = 70; i >= 0; i--) {
    const d = new Date(now);
    d.setDate(now.getDate() - i);
    const day = d.getDay();
    const value = day === 0 || day === 6 ? 0 : Math.max(0, Math.min(100, 60 + ((i * 37) % 45)));
    days.push({ date: d.toISOString().split("T")[0], value, label: `${value}%` });
  }
  return days;
}

const HEATMAP = buildHeatmap();

const TIMETABLE_DAYS = [
  { value: 1, label: "Mon", shortLabel: "M" },
  { value: 2, label: "Tue", shortLabel: "T" },
  { value: 3, label: "Wed", shortLabel: "W" },
  { value: 4, label: "Thu", shortLabel: "T" },
  { value: 5, label: "Fri", shortLabel: "F" },
];

const TIMETABLE_SLOTS = [
  { number: 1, start: "09:00", end: "10:00", label: "Slot 1" },
  { number: 2, start: "10:00", end: "11:00", label: "Slot 2" },
];

export default function UiKitPage({ initialTab = "overview" }: { initialTab?: (typeof TABS)[number]["key"] } = {}) {
  const tabsId = useId();
  const [tab, setTab] = useState<(typeof TABS)[number]["key"]>(initialTab);
  const [date, setDate] = useState(() => new Date().toISOString().split("T")[0]);
  const [density, setDensity] = useState("comfortable");

  return (
    <>
      <PageHeader
        icon={Palette}
        title="UI kit"
        description="ERP-style component library and appearance controls — every WorkZen component family in one place."
      />

      <SegmentedTabs
        tabs={[...TABS]}
        active={tab}
        onChange={(key) => setTab(key as typeof tab)}
        idPrefix={tabsId}
        panelMode="active"
        aria-label="UI kit sections"
      />

      <SegmentedTabPanel idPrefix={tabsId} tabKey={tab} activeKey={tab} className="mt-4 space-y-6">
        {tab === "overview" && (
          <>
            <Card>
              <CardHeader>
                <CardTitle as="h2">Appearance</CardTitle>
                <CardDescription>These controls drive the real workspace theme (stored per device).</CardDescription>
              </CardHeader>
              <CardContent>
                <AppearanceControls />
              </CardContent>
            </Card>

            <section className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
              <MetricCard label="Headcount" value={248} icon={Users} trend="up" trendValue="4.2%" description="Active employees" />
              <MetricCard
                label="Payroll this month"
                value="₹42.8L"
                icon={Wallet}
                iconColor="text-success"
                iconBgColor="bg-success-subtle"
                trend="up"
                trendValue="2.1%"
              />
              <MetricCard
                label="Attendance rate"
                value="96.4%"
                icon={Clock}
                iconColor="text-info"
                iconBgColor="bg-info-subtle"
                trend="down"
                trendValue="0.6%"
              />
              <MetricCard
                label="Open approvals"
                value={12}
                icon={AlertTriangle}
                iconColor="text-warning-foreground dark:text-warning"
                iconBgColor="bg-warning-subtle"
                description="Awaiting review"
              />
            </section>

            <section className="grid gap-4 md:grid-cols-3">
              <StatsCard title="Total employees" value="248" icon={<Users className="h-5 w-5" />} variant="primary" trend={{ value: 4.2, label: "vs last month" }} />
              <StatsCard title="On-time rate" value="96.4%" icon={<CheckCircle2 className="h-5 w-5" />} variant="success" trend={{ value: 1.8, label: "vs last week" }} />
              <StatsCard title="Pending approvals" value="12" icon={<AlertTriangle className="h-5 w-5" />} variant="warning" trend={{ value: -3, label: "vs yesterday" }} />
            </section>

            <section className="grid gap-4 md:grid-cols-3">
              <StatProgressCard title="Payroll processed" value={86} suffix="%" icon={Wallet} variant="primary" trend={{ value: 6, label: "this cycle" }} />
              <StatProgressCard title="Onboarding tasks" value={34} maxValue={50} icon={Users} variant="success" trend={{ value: 12 }} />
              <StatProgressCard title="Policy acknowledgements" value={72} suffix="%" icon={ShieldCheck} variant="default" showProgress />
            </section>

            <section className="grid gap-4 md:grid-cols-3">
              <ModuleDashboardCard
                title="Attendance"
                description="Track daily attendance, shifts and biometric sync."
                icon={Clock}
                badge={<Badge variant="success">Live</Badge>}
                stats={{ label: "Present today", value: "231 / 248" }}
              />
              <ModuleDashboardCard
                title="Payroll"
                description="Run payroll, review statutory deductions and payslips."
                icon={Wallet}
                color="text-success"
                bgColor="bg-success-subtle"
                gradient="from-success/10 to-transparent"
                borderColor="border-success/25"
                stats={{ label: "Next run", value: "28 Dec" }}
              />
              <ModuleDashboardCard
                title="Reports"
                description="Workforce analytics, compliance registers and exports."
                icon={LayoutDashboard}
                color="text-info"
                bgColor="bg-info-subtle"
                gradient="from-info/10 to-transparent"
                borderColor="border-info/25"
                stats={{ label: "Saved reports", value: 14 }}
              />
            </section>

            <section className="grid gap-4 sm:grid-cols-3 lg:grid-cols-6">
              <QuickActionCard label="Add employee" icon={Users} />
              <QuickActionCard label="Run payroll" icon={Wallet} />
              <QuickActionCard label="Approve leave" icon={CheckCircle2} />
              <QuickActionCard label="Mark attendance" icon={Clock} />
              <QuickActionCard label="Publish policy" icon={ShieldCheck} />
              <QuickActionCard label="Export report" icon={LayoutDashboard} />
            </section>
          </>
        )}

        {tab === "data" && (
          <>
            <section className="grid gap-4 md:grid-cols-3">
              <Card className="items-center p-6">
                <ProgressRing value={82} label="Goal completion" />
              </Card>
              <Card className="p-6">
                <p className="mb-3 text-sm font-semibold">Attendance badges</p>
                <div className="flex flex-wrap gap-2">
                  {(["present", "absent", "late", "excused", "holiday", "not_marked"] as const).map((s) => (
                    <AttendanceStatusBadge key={s} status={s} />
                  ))}
                </div>
              </Card>
              <Card className="p-6">
                <p className="mb-3 text-sm font-semibold">Badges & pills</p>
                <div className="flex flex-wrap gap-2">
                  <Badge>Primary</Badge>
                  <Badge variant="secondary">Secondary</Badge>
                  <Badge variant="success">Success</Badge>
                  <Badge variant="warning">Warning</Badge>
                  <Badge variant="info">Info</Badge>
                  <Badge variant="danger">Danger</Badge>
                  <Badge variant="outline">Outline</Badge>
                </div>
              </Card>
            </section>

            <AttendanceStatsGrid stats={{ total: 248, present: 231, absent: 9, late: 6, excused: 2, rate: 93.1 }} />

            <Card>
              <CardHeader>
                <CardTitle as="h2">Attendance navigator</CardTitle>
                <CardDescription>Day switcher used on attendance registers.</CardDescription>
              </CardHeader>
              <CardContent>
                <AttendanceDateNavigator
                  date={date}
                  onChange={setDate}
                  onNavigate={(days) => {
                    const d = new Date(date);
                    d.setDate(d.getDate() + days);
                    setDate(d.toISOString().split("T")[0]);
                  }}
                />
              </CardContent>
            </Card>

            <Card>
              <CardHeader>
                <CardTitle as="h2">Activity heatmap</CardTitle>
                <CardDescription>Rolling 10-week attendance intensity.</CardDescription>
              </CardHeader>
              <CardContent>
                <CalendarHeatmap data={HEATMAP} />
              </CardContent>
            </Card>

            <TimetableGrid
              title="Shift roster"
              subtitle="Weekly planning grid"
              days={TIMETABLE_DAYS}
              timeSlots={TIMETABLE_SLOTS}
              slots={[
                { id: "s1", dayOfWeek: 1, slotNumber: 1, title: "General shift", subtitle: "09:00 – 18:00", type: "REGULAR", startTime: "09:00", endTime: "18:00", metadata: { room: "HQ" } },
                { id: "s2", dayOfWeek: 3, slotNumber: 2, title: "Break", subtitle: "Lunch", type: "BREAK", startTime: "13:00", endTime: "14:00" },
              ]}
            />

            <div className="grid gap-4 md:grid-cols-3">
              <PlanCard
                plan={{
                  id: "growth",
                  name: "Growth",
                  slug: "growth",
                  price_monthly: 49,
                  price_yearly: 490,
                  description: "For growing teams that need payroll, attendance, leave and reports.",
                  is_active: true,
                  modules: [
                    { id: "m1", name: "Employees", slug: "employees" },
                    { id: "m2", name: "Payroll", slug: "payroll" },
                    { id: "m3", name: "Reports", slug: "reports" },
                  ],
                  permissions: [{ id: "p1", key: "payroll:run", action: "run" }],
                }}
              />
              <Card className="relative min-h-[240px] overflow-hidden p-6">
                <p className="text-sm font-semibold">Read-only overlay</p>
                <p className="mt-1 text-sm text-muted-foreground">Used when a record is view-only or locked.</p>
                <ReadOnlyOverlay visible text="View only" />
              </Card>
              <Card className="space-y-3 p-6">
                <p className="text-sm font-semibold">Loading states</p>
                <Skeleton className="h-5 w-40" />
                <Skeleton className="h-9 w-full" />
                <Skeleton className="h-24 w-full rounded-lg" />
              </Card>
            </div>
          </>
        )}

        {tab === "forms" && (
          <div className="grid gap-4 md:grid-cols-2">
            <Card>
              <CardHeader>
                <CardTitle as="h2">Buttons</CardTitle>
                <CardDescription>One primary action per area; quiet secondary paths.</CardDescription>
              </CardHeader>
              <CardContent className="flex flex-wrap items-center gap-2">
                <Button>Primary</Button>
                <Button variant="secondary">Secondary</Button>
                <Button variant="outline">Outline</Button>
                <Button variant="ghost">Ghost</Button>
                <Button variant="destructive">Delete</Button>
                <Button variant="link">Link</Button>
                <Button loading>Loading</Button>
                <Button disabled>Disabled</Button>
              </CardContent>
            </Card>

            <Card>
              <CardHeader>
                <CardTitle as="h2">Inputs</CardTitle>
                <CardDescription>Persistent labels, helper text and inline controls.</CardDescription>
              </CardHeader>
              <CardContent className="space-y-4">
                <div className="space-y-1.5">
                  <Label htmlFor="kit-name">Employee name</Label>
                  <Input id="kit-name" placeholder="e.g. Ananya Sharma" />
                  <p className="text-xs text-muted-foreground">As printed on official documents.</p>
                </div>
                <div className="flex items-center justify-between rounded-lg border p-3">
                  <div>
                    <p className="text-sm font-medium">Email notifications</p>
                    <p className="text-xs text-muted-foreground">Send digest emails for approvals.</p>
                  </div>
                  <Switch aria-label="Email notifications" defaultChecked />
                </div>
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <p className="text-sm font-medium">Review scope</p>
                  <Segmented
                    aria-label="Review scope"
                    options={[
                      { value: "team", label: "Team" },
                      { value: "org", label: "Org" },
                    ]}
                    value={density}
                    onChange={setDensity}
                  />
                </div>
              </CardContent>
            </Card>
          </div>
        )}
      </SegmentedTabPanel>
    </>
  );
}
