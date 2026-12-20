"use client";

// Tenant dashboard - now mounted through the widget framework (issue #41).
//
// The page keeps its data ownership (overview polling, onboarding query) and
// the existing section components; the widget framework (registry, 12-column
// grid, placement moves, per-user persistence) only decides WHAT is shown and
// in which order. Persona defaults come from the signed-in role
// (roleKeyForUserRole), the layout persists per user in localStorage, and
// every widget is re-filtered by permission on load. The setup checklist and
// the empty-workspace state stay page-level, outside the grid.

import { useCallback, useMemo, useState, type ReactNode } from "react";
import { useQuery } from "@tanstack/react-query";
import { Bell, CalendarDays, ChevronRight, LayoutGrid, RefreshCw, UserRound } from "lucide-react";
import { ChartCard } from "@/components/shared/ChartCard";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import {
  DashboardGrid,
  clearLayout,
  loadLayout,
  packPlacedWidgets,
  saveLayout,
} from "@/components/dashboard/dashboard-grid";
import { SetupChecklist, type OnboardingItem } from "@/modules/lifecycle/ui/SetupChecklist";
import { api } from "@/shared/middleware/client-api.client";
import { Link } from "@/components/layout/router.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { useTenantSession, usePermissions } from "@/modules/auth/services/session-store.client";
import type { DashboardLayout, PlacedWidget } from "@/lib/widgets/types";
import { CelebrationsCard } from "./CelebrationsCard";
import { DashboardActivity } from "./DashboardActivity";
import { DashboardCharts } from "./DashboardCharts";
import { DashboardKpis } from "./DashboardKpis";
import { PendingLeavesCard } from "./PendingLeavesCard";
import { WhosOutCard } from "./WhosOutCard";
import { ChartFallback } from "./DashboardShared";
import { EmptyWorkspaceCard } from "./EmptyWorkspaceCard";
import {
  DASHBOARD_WIDGET_DEFINITIONS,
  dashboardPersona,
  defaultDashboardLayoutFor,
  storageRoleFor,
  visibleDashboardWidgets,
} from "./dashboard-widgets";
import { useOverviewPolling } from "@/hooks/use-overview-polling";

const ONBOARDING_DISMISS_KEY = "mhr-onboarding-dismissed";

// Dismissal is per workspace + user: one owner hiding the checklist must not
// hide it for the next tenant created in the same browser.
function checklistDismissKey(tenantId?: string, userId?: string): string {
  return `${ONBOARDING_DISMISS_KEY}:${tenantId ?? "unknown"}:${userId ?? "anonymous"}`;
}

function readChecklistDismissed(key: string): boolean {
  try {
    return localStorage.getItem(key) === "1" || sessionStorage.getItem(key) === "1";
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

function DashboardQuickActions() {
  const actions = [
    { label: "My workspace", to: "/app/ess", icon: UserRound },
    { label: "Apply for leave", to: "/app/leave", icon: CalendarDays },
    { label: "Notifications", to: "/app/notifications", icon: Bell },
  ];
  return (
    <Card className="h-full">
      <CardHeader className="pb-3">
        <CardTitle className="text-sm">Quick actions</CardTitle>
      </CardHeader>
      <CardContent className="space-y-1">
        {actions.map(({ label, to, icon: Icon }) => (
          <Link
            key={to}
            to={to}
            className="group flex items-center gap-2.5 rounded-md px-2 py-2 text-sm font-medium text-foreground transition-colors duration-(--motion-duration-fast) hover:bg-accent focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          >
            <span className="flex h-7 w-7 shrink-0 items-center justify-center rounded-md bg-muted/70 text-muted-foreground transition-colors duration-(--motion-duration-fast) group-hover:bg-primary/10 group-hover:text-primary">
              <Icon className="h-4 w-4" aria-hidden="true" />
            </span>
            <span className="flex-1 truncate">{label}</span>
            <ChevronRight className="h-3.5 w-3.5 shrink-0 text-muted-foreground/60 transition-transform duration-(--motion-duration-fast) group-hover:translate-x-0.5 group-hover:text-foreground" aria-hidden="true" />
          </Link>
        ))}
      </CardContent>
    </Card>
  );
}

/**
 * The widget grid + customize dialog. Keyed by the storage role from the
 * caller so a different signed-in user never inherits the previous state.
 */
function DashboardWidgetGrid({
  persona,
  storageRole,
  permissions,
  renderWidget,
}: {
  persona: ReturnType<typeof dashboardPersona>;
  storageRole: string;
  permissions: string[];
  renderWidget: (widgetId: string) => ReactNode;
}) {
  const [layout, setLayout] = useState<DashboardLayout>(() =>
    loadLayout(storageRole, defaultDashboardLayoutFor(persona, storageRole)),
  );
  const [customizeOpen, setCustomizeOpen] = useState(false);

  const visible = useMemo(
    () => visibleDashboardWidgets(layout.widgets, permissions),
    [layout.widgets, permissions],
  );

  // Persist exactly what the user sees: permission-hidden placements are
  // filtered in memory and only written when the user actually changes the
  // layout (so a temporary permission loss never destroys the stored entry).
  const applyLayout = useCallback(
    (widgets: PlacedWidget[]) => {
      const next: DashboardLayout = { ...layout, widgets };
      setLayout(next);
      saveLayout(next);
    },
    [layout],
  );

  const allowedDefinitions = DASHBOARD_WIDGET_DEFINITIONS.filter((definition) =>
    definition.permissions.every((permission) => hasPerm(permissions, permission)),
  );

  const toggleWidget = (widgetId: string, on: boolean) => {
    const definition = DASHBOARD_WIDGET_DEFINITIONS.find((d) => d.id === widgetId);
    if (!definition) return;
    if (on) {
      const { w, h } = definition.gridConfig;
      applyLayout(
        // Explicit normaliser: adding a widget re-flows the shelf layout.
        packPlacedWidgets([...visible, { widgetId, x: 0, y: 0, w, h }]),
      );
    } else {
      applyLayout(visible.filter((placed) => placed.widgetId !== widgetId));
    }
  };

  const resetToDefaults = () => {
    clearLayout(storageRole);
    setLayout(defaultDashboardLayoutFor(persona, storageRole));
  };

  const visibleIds = new Set(visible.map((placed) => placed.widgetId));

  return (
    <>
      <div className="flex items-center justify-between gap-3">
        <h2 className="text-xs font-semibold uppercase tracking-[0.08em] text-muted-foreground">
          Your dashboard
        </h2>
        <Button type="button" variant="outline" size="sm" onClick={() => setCustomizeOpen(true)}>
          <LayoutGrid className="h-3.5 w-3.5" aria-hidden="true" /> Customize
        </Button>
      </div>

      {visible.length === 0 ? (
        <Card>
          <CardContent className="p-0">
            <EmptyState
              icon={LayoutGrid}
              title="Your dashboard is empty"
              description="Add widgets you care about - or reset to the layout for your role."
              action={
                <div className="flex flex-wrap justify-center gap-2">
                  <Button type="button" size="sm" onClick={() => setCustomizeOpen(true)}>
                    Add widgets
                  </Button>
                  <Button type="button" variant="outline" size="sm" onClick={resetToDefaults}>
                    Reset to default
                  </Button>
                </div>
              }
            />
          </CardContent>
        </Card>
      ) : (
        <DashboardGrid
          layout={{ ...layout, widgets: visible }}
          widgets={DASHBOARD_WIDGET_DEFINITIONS}
          onLayoutChange={(next) => applyLayout(next.widgets)}
          aria-label="Dashboard widgets"
          renderWidget={({ placed }) => renderWidget(placed.widgetId)}
        />
      )}

      <Dialog open={customizeOpen} onOpenChange={setCustomizeOpen}>
        <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-md">
          <DialogHeader>
            <DialogTitle>Customize dashboard</DialogTitle>
            <DialogDescription>
              Add or remove widgets you can access. Reorder with each widget&apos;s move
              buttons or by dragging its handle.
            </DialogDescription>
          </DialogHeader>
          <div className="space-y-2">
            {allowedDefinitions.map((definition) => (
              <div
                key={definition.id}
                className="flex items-center justify-between gap-3 rounded-md border p-3"
              >
                <label htmlFor={`widget-toggle-${definition.id}`} className="text-sm font-medium">
                  {definition.title}
                </label>
                <Switch
                  id={`widget-toggle-${definition.id}`}
                  checked={visibleIds.has(definition.id)}
                  onCheckedChange={(checked) => toggleWidget(definition.id, checked)}
                />
              </div>
            ))}
            {allowedDefinitions.length === 0 && (
              <p className="text-sm text-muted-foreground">
                No widgets are available for your permissions.
              </p>
            )}
          </div>
          <div className="flex justify-end pt-2">
            <Button type="button" variant="outline" size="sm" onClick={resetToDefaults}>
              Reset to default
            </Button>
          </div>
        </DialogContent>
      </Dialog>
    </>
  );
}

export default function DashboardPage() {
  const session = useTenantSession();
  const permissions = usePermissions();
  const isOwner = session?.user.role === "OWNER";
  const canApproveLeave = hasPerm(permissions, "leave:approve");
  const canViewLeave = hasPerm(permissions, "leave:read_all");
  const canViewRecruitment = hasPerm(permissions, "recruitment:read");
  const canViewAttendance = hasPerm(permissions, "attendance:read_all")
    && session?.tenant.features.attendance !== false
    && (session?.planModules ?? []).includes("attendance");
  const canViewEmployees = hasPerm(permissions, "employees:read");

  const dismissKey = checklistDismissKey(session?.tenant.id, session?.user.id);
  const [checklistDismissed, setChecklistDismissed] = useState(() => readChecklistDismissed(dismissKey));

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
      localStorage.setItem(dismissKey, "1");
      sessionStorage.setItem(dismissKey, "1");
    } catch {
      /* private mode */
    }
    setChecklistDismissed(true);
  }, [dismissKey]);

  if (!hasPerm(permissions, "employees:read")) {
    return (
      <>
        <PageHeader icon={LayoutGrid} animate title="Dashboard" description="Workforce overview for people managers." />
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

  const renderWidget = (widgetId: string): ReactNode => {
    if (loading || !data) {
      switch (widgetId) {
        case "kpi":
          return <KpiSkeleton variant="strip" count={6} />;
        case "chart":
          return (
            <ChartCard title="Workforce insights">
              <ChartFallback />
            </ChartCard>
          );
        case "quick-actions":
          return <DashboardQuickActions />;
        default:
          return <CardListSkeleton />;
      }
    }
    switch (widgetId) {
      case "kpi":
        return (
          <DashboardKpis
            data={data}
            canViewRecruitment={canViewRecruitment}
            canViewLeave={canViewLeave}
            canViewAttendance={canViewAttendance}
            canViewEmployees={canViewEmployees}
          />
        );
      case "chart":
        return <DashboardCharts data={data} />;
      case "table":
        return (
          <PendingLeavesCard
            requests={data.pendingLeaveRequests}
            canApprove={canApproveLeave}
            canViewLeave={canViewLeave}
          />
        );
      case "list":
        return (
          <WhosOutCard
            whosOut={data.whosOut}
            whosOutTotal={data.whosOutTotal}
            upcomingHolidays={data.upcomingHolidays}
          />
        );
      case "activity-feed":
        return <DashboardActivity data={data} canViewRecruitment={canViewRecruitment} />;
      case "calendar":
        return <CelebrationsCard data={data} />;
      case "quick-actions":
        return <DashboardQuickActions />;
      default:
        return null;
    }
  };

  const persona = dashboardPersona(session?.user.role);
  const storageRole = storageRoleFor(persona, session?.user.id);

  return (
    <div className="flex flex-col gap-6">
      {/* Masthead: concise greeting + freshness status & refresh trigger. */}
      <header className="flex flex-wrap items-start justify-between gap-4 rounded-2xl border-0 bg-gradient-to-r from-primary to-primary/80 px-5 py-5 text-primary-foreground shadow-card">
        <div className="min-w-0">
          <p className="text-2xs font-semibold uppercase tracking-[0.08em] text-primary-foreground/80">
            {greetingForHour(now.getHours())} · {todayLabel}
          </p>
          <h1 className="mt-1.5 text-title font-semibold leading-7 tracking-tight text-primary-foreground">
            Hello, {firstName}
          </h1>
          <p className="mt-1 text-sm text-primary-foreground/80">
            Here&apos;s what&apos;s happening at {session?.tenant.name ?? "your workspace"} today.
          </p>
        </div>
        {!loading && (
          <div className="flex items-center gap-2 text-xs text-muted-foreground">
            <span className="inline-flex items-center gap-1.5 rounded-full border border-white/20 bg-white/15 px-2.5 py-1 text-2xs font-medium tabular-nums text-primary-foreground/90">
              <span className="h-1.5 w-1.5 shrink-0 rounded-full bg-primary" aria-hidden="true" />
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
              className="h-8 w-8 border-white/20 text-primary-foreground/90 hover:bg-white/10 hover:text-primary-foreground"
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
          {onboardingSection}
          <DashboardWidgetGrid
            key={storageRole}
            persona={persona}
            storageRole={storageRole}
            permissions={permissions}
            renderWidget={renderWidget}
          />
        </>
      )}
    </div>
  );
}
