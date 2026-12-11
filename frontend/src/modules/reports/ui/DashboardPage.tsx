"use client";

// Tenant dashboard — people overview for roles with employees:read.
// Owner additionally sees the setup checklist while onboarding is incomplete.
import { useCallback, useState, type ReactNode } from "react";
import { useQuery } from "@tanstack/react-query";
import { ChartCard } from "@/components/shared/ChartCard";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { Card, CardContent } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { SetupChecklist, type OnboardingItem } from "@/modules/lifecycle/ui/SetupChecklist";
import { api } from "@/shared/middleware/client-api.client";
import { navigate } from "@/components/layout/router.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { useTenantSession, usePermissions } from "@/modules/auth/services/session-store.client";
import { quickActionsFor } from "@/modules/tenant-workspace/services/quick-actions";
import { AttendanceTodayCard } from "./AttendanceTodayCard";
import { CelebrationsCard } from "./CelebrationsCard";
import { DashboardActivity } from "./DashboardActivity";
import { DashboardCharts } from "./DashboardCharts";
import { DashboardKpis } from "./DashboardKpis";
import { LeaveSummaryCard } from "./LeaveSummaryCard";
import { PendingLeavesCard } from "./PendingLeavesCard";
import { WhosOutCard } from "./WhosOutCard";
import { ChartFallback } from "./DashboardShared";
import { useOverviewPolling } from "@/hooks/use-overview-polling";

function greetingForHour(hour: number): string {
  if (hour < 12) return "Good morning";
  if (hour < 17) return "Good afternoon";
  return "Good evening";
}

export default function DashboardPage() {
  const session = useTenantSession();
  const permissions = usePermissions();
  const isOwner = session?.user.role === "OWNER";
  const canApproveLeave = hasPerm(permissions, "leave:approve");
  const canViewLeave = hasPerm(permissions, "leave:read_all");
  const canViewRecruitment = hasPerm(permissions, "recruitment:read");

  // Same permission/feature-filtered list as the topbar Create menu.
  const quickActions = quickActionsFor(
    permissions,
    session?.tenant.features ?? {},
    session?.planModules ?? [],
  );

  const [checklistDismissed, setChecklistDismissed] = useState(() => {
    try {
      return sessionStorage.getItem("mhr-onboarding-dismissed") === "1";
    } catch {
      return false;
    }
  });

  // Overview query + visibility-gated polling now live in the hook (B2);
  // queryKey/fetcher/enabled gate identical to the former inline query.
  const overview = useOverviewPolling({ enabled: hasPerm(permissions, "employees:read") });
  const onboarding = useQuery({
    queryKey: ["tenant", "onboarding"],
    queryFn: () => api.get<{ items: OnboardingItem[]; done: number; total: number }>("/api/v1/tenant/onboarding"),
    enabled: isOwner && !checklistDismissed,
  });
  const refetchOverview = overview.refetch;
  const handleRetry = useCallback(() => {
    void refetchOverview();
  }, [refetchOverview]);
  const refetchOnboarding = onboarding.refetch;
  const handleOnboardingRetry = useCallback(() => {
    void refetchOnboarding();
  }, [refetchOnboarding]);

  if (!hasPerm(permissions, "employees:read")) {
    return (
      <>
        <PageHeader title="Dashboard" description="Workforce overview for people managers." />
        <RestrictedState what="view the workforce dashboard" />
      </>
    );
  }

  if (overview.isError) {
    return (
      <>
        <PageHeader title="Dashboard" description="Workforce overview for people managers." />
        <InlineErrorMessage message={overview.error.message} onRetry={handleRetry} />
      </>
    );
  }

  const data = overview.data;
  const loading = overview.isLoading || !data;
  const firstName = (session?.user.name ?? "there").split(" ")[0];
  const now = new Date();
  const todayLabel = now.toLocaleDateString("en-IN", { weekday: "long", day: "numeric", month: "long" });

  return (
    <div className="flex flex-col gap-5">
      {/* Masthead: greeting + the permission-filtered quick-create strip. */}
      <header className="flex flex-wrap items-start justify-between gap-4 border-b pb-4">
        <div className="min-w-0">
          <p className="text-2xs font-semibold uppercase tracking-[0.08em] text-muted-foreground">
            {greetingForHour(now.getHours())} · {todayLabel}
          </p>
          <h1 className="mt-1.5 text-title font-semibold leading-7 tracking-tight">
            Hello, {firstName}
          </h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Here&apos;s what&apos;s happening at {session?.tenant.name ?? "your workspace"} today.
          </p>
        </div>
        {quickActions.length >= 2 && !loading && (
          <div className="flex flex-wrap items-center gap-1.5">
            {quickActions.slice(0, 6).map(({ label, icon: Icon, to }) => (
              <button
                key={to}
                onClick={() => navigate(to)}
                className="inline-flex items-center gap-1.5 rounded-md border bg-card px-2.5 py-1.5 text-xs font-medium shadow-card transition-colors hover:border-primary/40 hover:bg-primary/5 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
              >
                <Icon className="h-3.5 w-3.5 text-primary" />
                {label}
              </button>
            ))}
          </div>
        )}
      </header>

      {isOwner && !checklistDismissed && onboarding.isError && (
        <InlineErrorMessage message={onboarding.error.message} onRetry={handleOnboardingRetry} />
      )}
      {isOwner && !checklistDismissed && onboarding.isLoading && (
        <Skeleton className="h-28 w-full rounded-lg" aria-label="Loading setup checklist" />
      )}

      {isOwner && onboarding.data && !checklistDismissed && (
        <SetupChecklist
          items={onboarding.data.items}
          onDismiss={() => {
            try {
              sessionStorage.setItem("mhr-onboarding-dismissed", "1");
            } catch {
              /* private mode */
            }
            setChecklistDismissed(true);
          }}
        />
      )}

      <section className="space-y-3">
        <SectionHeading
          title="Today at a glance"
          action={
            hasPerm(permissions, "reports:read") ? (
              <button
                onClick={() => navigate("/app/reports")}
                className="text-xs font-medium text-primary hover:underline"
              >
                View reports
              </button>
            ) : null
          }
        />
        {loading ? <KpiSkeleton count={6} /> : <DashboardKpis data={data} canViewRecruitment={canViewRecruitment} canViewLeave={canViewLeave} />}
      </section>

      <section className="space-y-3">
        <SectionHeading title="Workforce insights" />
        {loading ? (
          <div className="grid gap-4 lg:grid-cols-3">
            <ChartCard title="Attendance trend" className="lg:col-span-2"><ChartFallback /></ChartCard>
            <ChartCard title="People by department"><ChartFallback /></ChartCard>
          </div>
        ) : (
          <DashboardCharts data={data} />
        )}
      </section>

      <section className="space-y-3">
        <SectionHeading title="Time off & people" />
        {loading ? (
          <div className="grid gap-4 lg:grid-cols-3">
            {[0, 1, 2].map((i) => (
              <Card key={i} className="shadow-xs"><CardContent className="p-5"><ChartFallback className="h-36" /></CardContent></Card>
            ))}
          </div>
        ) : (
          <div className="grid gap-4 lg:grid-cols-3">
            <PendingLeavesCard canApprove={canApproveLeave} canViewLeave={canViewLeave} requests={data.pendingLeaveRequests} />
            <WhosOutCard whosOut={data.whosOut} whosOutTotal={data.whosOutTotal} upcomingHolidays={data.upcomingHolidays} />
            <CelebrationsCard data={data} />
          </div>
        )}
      </section>

      <section className="space-y-3">
        <SectionHeading title="Attendance & leave" />
        {loading ? (
          <div className="grid gap-4 lg:grid-cols-2">
            <Card className="shadow-xs"><CardContent className="p-5"><ChartFallback className="h-36" /></CardContent></Card>
            <Card className="shadow-xs"><CardContent className="p-5"><ChartFallback className="h-36" /></CardContent></Card>
          </div>
        ) : (
          <div className="grid gap-4 lg:grid-cols-2">
            <AttendanceTodayCard kpis={data.kpis} />
            <LeaveSummaryCard requests={data.pendingLeaveRequests} canViewLeave={canViewLeave} />
          </div>
        )}
      </section>

      {loading ? (
          <div className="grid gap-4 lg:grid-cols-2">
            <Card className="shadow-xs"><CardContent className="p-5"><ChartFallback className="h-36" /></CardContent></Card>
            <Card className="shadow-xs"><CardContent className="p-5"><ChartFallback className="h-36" /></CardContent></Card>
          </div>
        ) : (
          <DashboardActivity data={data} canViewRecruitment={canViewRecruitment} />
        )}
    </div>
  );
}

function SectionHeading({ title, action }: { title: string; action?: ReactNode }) {
  return (
    <div className="flex items-center justify-between gap-3">
      <h2 className="text-2xs font-semibold uppercase tracking-[0.09em] text-muted-foreground">{title}</h2>
      {action}
    </div>
  );
}
