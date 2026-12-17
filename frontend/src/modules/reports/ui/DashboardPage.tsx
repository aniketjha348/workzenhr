"use client";

// Tenant dashboard — people overview for roles with employees:read.
// Owner additionally sees the setup checklist while onboarding is incomplete.
import { useCallback, useState, type ReactNode } from "react";
import { useQuery } from "@tanstack/react-query";
import { RefreshCw } from "lucide-react";
import { ChartCard } from "@/components/shared/ChartCard";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { SetupChecklist, type OnboardingItem } from "@/modules/lifecycle/ui/SetupChecklist";
import { api } from "@/shared/middleware/client-api.client";
import { navigate } from "@/components/layout/router.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { useTenantSession, usePermissions } from "@/modules/auth/services/session-store.client";
import { CelebrationsCard } from "./CelebrationsCard";
import { DashboardActivity } from "./DashboardActivity";
import { DashboardCharts } from "./DashboardCharts";
import { DashboardKpis } from "./DashboardKpis";
import { PendingLeavesCard } from "./PendingLeavesCard";
import { WhosOutCard } from "./WhosOutCard";
import { ChartFallback } from "./DashboardShared";
import { EmptyWorkspaceCard } from "./EmptyWorkspaceCard";
import { useOverviewPolling } from "@/hooks/use-overview-polling";

const ONBOARDING_DISMISS_KEY = "mhr-onboarding-dismissed";

function readChecklistDismissed(): boolean {
  try {
    return (
      localStorage.getItem(ONBOARDING_DISMISS_KEY) === "1" ||
      sessionStorage.getItem(ONBOARDING_DISMISS_KEY) === "1"
    );
  } catch {
    return false;
  }
}

function greetingForHour(hour: number): string {
  if (hour < 12) return "Good morning";
  if (hour < 17) return "Good afternoon";
  return "Good evening";
}

function CardListSkeleton({ rows = 3 }: { rows?: number }) {
  return (
    <Card>
      <CardHeader className="pb-3">
        <Skeleton className="h-4 w-36" />
        <Skeleton className="mt-1.5 h-3 w-48" />
      </CardHeader>
      <CardContent className="space-y-3">
        {Array.from({ length: rows }).map((_, i) => (
          <div key={i} className="flex items-center gap-3">
            <Skeleton className="h-8 w-8 shrink-0 rounded-full" />
            <div className="min-w-0 flex-1 space-y-1.5">
              <Skeleton className="h-3.5 w-3/4" />
              <Skeleton className="h-3 w-1/2" />
            </div>
          </div>
        ))}
      </CardContent>
    </Card>
  );
}

export default function DashboardPage() {
  const session = useTenantSession();
  const permissions = usePermissions();
  const isOwner = session?.user.role === "OWNER";
  const canApproveLeave = hasPerm(permissions, "leave:approve");
  const canViewLeave = hasPerm(permissions, "leave:read_all");
  const canViewRecruitment = hasPerm(permissions, "recruitment:read");

  const [checklistDismissed, setChecklistDismissed] = useState(readChecklistDismissed);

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
  const handleDismissChecklist = useCallback(() => {
    try {
      localStorage.setItem(ONBOARDING_DISMISS_KEY, "1");
      sessionStorage.setItem(ONBOARDING_DISMISS_KEY, "1");
    } catch {
      /* private mode */
    }
    setChecklistDismissed(true);
  }, []);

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
        <InlineErrorMessage message={overview.error.message} error={overview.error} onRetry={handleRetry} />
      </>
    );
  }

  const data = overview.data;
  const loading = overview.isLoading || !data;
  // No employee records yet: the zero-KPI grid would read as broken, not new.
  const emptyWorkspace = !loading && data.kpis.totalEmployees === 0;
  const dataUpdatedAt = overview.dataUpdatedAt;
  const firstName = (session?.user.name ?? "there").split(" ")[0];
  const now = new Date();
  const todayLabel = now.toLocaleDateString("en-IN", { weekday: "long", day: "numeric", month: "long" });

  const onboardingSection =
    isOwner && !checklistDismissed ? (
      onboarding.isError ? (
        <InlineErrorMessage message={onboarding.error.message} error={onboarding.error} onRetry={handleOnboardingRetry} />
      ) : onboarding.isLoading ? (
        <Card className="border-primary/30">
          <CardContent className="space-y-3 p-5">
            <div className="flex items-start justify-between gap-3">
              <div className="space-y-1.5">
                <Skeleton className="h-4 w-40" />
                <Skeleton className="h-3 w-72" />
              </div>
              <Skeleton className="h-7 w-7 rounded-md" />
            </div>
            <Skeleton className="h-1.5 w-full rounded-full" />
            <div className="grid gap-2 pt-1 sm:grid-cols-2">
              {[0, 1, 2, 3].map((i) => (
                <Skeleton key={i} className="h-14 w-full rounded-lg" />
              ))}
            </div>
          </CardContent>
        </Card>
      ) : onboarding.data ? (
        <SetupChecklist items={onboarding.data.items} onDismiss={handleDismissChecklist} />
      ) : null
    ) : null;

  return (
    <div className="flex flex-col gap-6">
      {/* Masthead: concise greeting + freshness status & refresh trigger. */}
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
        {!loading && (
          <div className="flex items-center gap-2 text-xs text-muted-foreground">
            <span className="tabular-nums">
              Updated{" "}
              {new Date(dataUpdatedAt).toLocaleTimeString("en-IN", { hour: "2-digit", minute: "2-digit" })}
            </span>
            <Button
              type="button"
              variant="outline"
              size="icon"
              onClick={handleRetry}
              disabled={overview.isFetching}
              aria-label="Refresh dashboard data"
              title="Refresh dashboard data"
              className="h-8 w-8 text-muted-foreground hover:text-foreground"
            >
              <RefreshCw className={overview.isFetching ? "h-3.5 w-3.5 animate-spin" : "h-3.5 w-3.5"} aria-hidden="true" />
            </Button>
          </div>
        )}
      </header>

      {emptyWorkspace ? (
        <>
          {onboardingSection}
          <EmptyWorkspaceCard
            canAddEmployees={hasPerm(permissions, "employees:write")}
            canManageOrg={hasPerm(permissions, "org:write")}
          />
        </>
      ) : (
        <>
          <section className="space-y-3">
            <SectionHeading
              title="Today at a glance"
              action={
                hasPerm(permissions, "reports:read") ? (
                  <Button
                    type="button"
                    variant="link"
                    size="sm"
                    data-compact=""
                    onClick={() => navigate("/app/reports")}
                    className="h-auto p-0 text-xs"
                  >
                    View reports
                  </Button>
                ) : null
              }
            />
            {loading ? <KpiSkeleton variant="strip" count={6} /> : <DashboardKpis data={data} canViewRecruitment={canViewRecruitment} canViewLeave={canViewLeave} />}
          </section>

          <section className="space-y-3">
            <SectionHeading title="Workforce insights" />
            {loading ? (
              <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
                <ChartCard title="Attendance trend" className="md:col-span-2"><ChartFallback /></ChartCard>
                <ChartCard title="People by department" className="md:col-span-2 lg:col-span-1"><ChartFallback /></ChartCard>
              </div>
            ) : (
              <DashboardCharts data={data} />
            )}
          </section>

          {onboardingSection}

          <section className="space-y-3">
            <SectionHeading title="Time off & people" />
            {loading ? (
              <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
                {[0, 1, 2].map((i) => (
                  <CardListSkeleton key={i} />
                ))}
              </div>
            ) : (
              <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
                <PendingLeavesCard canApprove={canApproveLeave} canViewLeave={canViewLeave} requests={data.pendingLeaveRequests} />
                <WhosOutCard whosOut={data.whosOut} whosOutTotal={data.whosOutTotal} upcomingHolidays={data.upcomingHolidays} />
                <CelebrationsCard data={data} />
              </div>
            )}
          </section>

          <section className="space-y-3">
            <SectionHeading title="Activity & hiring" />
            {loading ? (
              <div className="grid gap-4 md:grid-cols-2">
                <CardListSkeleton rows={4} />
                <CardListSkeleton rows={3} />
              </div>
            ) : (
              <DashboardActivity data={data} canViewRecruitment={canViewRecruitment} />
            )}
          </section>
        </>
      )}
    </div>
  );
}

function SectionHeading({ title, action }: { title: string; action?: ReactNode }) {
  return (
    <div className="flex items-center justify-between gap-3">
      <h2 className="text-xs font-semibold uppercase tracking-[0.08em] text-muted-foreground">{title}</h2>
      {action}
    </div>
  );
}
