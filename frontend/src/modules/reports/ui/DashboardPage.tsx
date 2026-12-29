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
import { ArrowUpRight, Bell, CalendarDays, Check, LayoutGrid, Move, RefreshCw, Sparkles, UserRound, Zap } from "lucide-react";
import { ChartCard } from "@/components/shared/ChartCard";
import { EmptyState } from "@/components/shared/EmptyState";
import { FadeIn } from "@/components/shared/Motion";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader } from "@/components/ui/card";
import {
  Dialog,
  DialogClose,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import { Link } from "@/components/layout/router.client";
import {
  DashboardGrid,
  clearLayout,
  loadLayout,
  packPlacedWidgets,
  saveLayout,
} from "@/components/dashboard/dashboard-grid";
import { SetupChecklist, type OnboardingItem } from "@/modules/lifecycle/ui/SetupChecklist";
import { AIInsightPanel } from "@/components/ai/ai-insight-panel";
import { serverInsightGateway } from "@/components/dashboard/widget-mount";
import type { InsightContextInput } from "@/lib/ai/context";
import { buildInsightContext } from "@/lib/ai/context";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { useTenantSession, usePermissions } from "@/modules/auth/services/session-store.client";
import type { DashboardLayout, PlacedWidget } from "@/lib/widgets/types";
import { CelebrationsCard } from "./CelebrationsCard";
import { DashboardActivity } from "./DashboardActivity";
import { DashboardCharts } from "./DashboardCharts";
import { DashboardKpis } from "./DashboardKpis";
import { PendingLeavesCard } from "./PendingLeavesCard";
import { WhosOutCard } from "./WhosOutCard";
import { ChartFallback, type OverviewDTO } from "./DashboardShared";
import { EmptyWorkspaceCard } from "./EmptyWorkspaceCard";
import {
  DASHBOARD_WIDGET_DEFINITIONS,
  dashboardPersona,
  dashboardQuickActions,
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

function CardListSkeleton({ rows = 3 }: { rows?: number }) {
  return (
    <Card className="gap-0 rounded-lg p-5 shadow-xs">
      <CardHeader className="px-0 pb-4">
        <Skeleton className="h-5 w-36" />
        <Skeleton className="mt-1.5 h-3 w-48" />
      </CardHeader>
      <CardContent className="space-y-3 px-0">
        {Array.from({ length: rows }).map((_, i) => (
          <div key={i} className="flex items-center gap-3 rounded-lg bg-muted p-3">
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

const QUICK_ACTION_ICONS = {
  workspace: UserRound,
  leave: CalendarDays,
  notifications: Bell,
} as const;

function DashboardQuickActions({
  permissions,
  features,
  planModules,
}: {
  permissions: string[];
  features: Record<string, boolean>;
  planModules: string[];
}) {
  const actions = dashboardQuickActions(permissions, features, planModules);
  const colsClass =
    actions.length <= 1
      ? "grid-cols-1"
      : actions.length === 2
        ? "grid-cols-1 sm:grid-cols-2"
        : "grid-cols-1 sm:grid-cols-2 xl:grid-cols-3";
  return (
    <FadeIn className="h-full">
      <section className="flex h-full flex-col rounded-xl border border-border/80 bg-card p-5 shadow-card sm:p-6">
        <div className="mb-4 flex items-center gap-3">
          <span className="flex h-10 w-10 items-center justify-center rounded-xl border border-warning/20 bg-warning-subtle text-warning-foreground dark:text-warning">
            <Zap className="h-[18px] w-[18px]" aria-hidden="true" />
          </span>
          <div className="min-w-0">
            <h3 className="text-base font-semibold tracking-tight text-foreground">Quick actions</h3>
            <p className="mt-0.5 text-xs leading-5 text-muted-foreground">Shortcuts based on your access.</p>
          </div>
        </div>
        <div className={`grid flex-1 content-start gap-2.5 ${colsClass}`}>
          {actions.map(({ id, label, to }) => {
            const Icon = QUICK_ACTION_ICONS[id];
            return (
              <Link
                key={id}
                to={to}
                className="group flex min-h-14 items-center gap-3 rounded-xl border border-border/70 bg-muted/25 p-3 text-left text-sm font-medium text-foreground outline-none transition-[transform,border-color,background-color,box-shadow] duration-(--motion-duration-standard) hover:-translate-y-0.5 hover:border-primary/30 hover:bg-card hover:shadow-pop focus-visible:ring-[3px] focus-visible:ring-ring/50"
              >
                <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary-strong ring-1 ring-inset ring-primary/10 transition-transform duration-(--motion-duration-fast) group-hover:scale-105">
                  <Icon className="h-4 w-4" aria-hidden="true" />
                </span>
                <span className="min-w-0 flex-1 leading-5">{label}</span>
                <ArrowUpRight className="h-4 w-4 shrink-0 text-muted-foreground opacity-60 transition-[opacity,transform,color] duration-(--motion-duration-fast) group-hover:-translate-y-0.5 group-hover:translate-x-0.5 group-hover:text-primary-strong group-hover:opacity-100" aria-hidden="true" />
              </Link>
            );
          })}
        </div>
      </section>
    </FadeIn>
  );
}

/**
 * The widget grid + customize dialog.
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
  const [editingLayout, setEditingLayout] = useState(false);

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
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-lg font-semibold text-foreground">Dashboard widgets</h2>
        <div className="flex items-center gap-2">
          {visible.length > 1 && (
            <Button
              type="button"
              variant={editingLayout ? "secondary" : "outline"}
              size="sm"
              aria-pressed={editingLayout}
              onClick={() => setEditingLayout((v) => !v)}
            >
              {editingLayout ? (
                <>
                  <Check className="h-3.5 w-3.5" aria-hidden="true" /> Done
                </>
              ) : (
                <>
                  <Move className="h-3.5 w-3.5" aria-hidden="true" /> Edit layout
                </>
              )}
            </Button>
          )}
          <Button type="button" variant="default" size="sm" onClick={() => setCustomizeOpen(true)}>
            <LayoutGrid className="h-3.5 w-3.5" aria-hidden="true" /> Customize
          </Button>
        </div>
      </div>

      {visible.length === 0 ? (
        <Card className="rounded-lg p-5">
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
          editable={editingLayout}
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
                className="flex items-center justify-between gap-3 rounded-lg border border-border bg-muted/40 p-3"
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
          <div className="flex items-center justify-between gap-2 pt-2">
            <Button type="button" variant="outline" size="sm" onClick={resetToDefaults}>
              Reset to default
            </Button>
            <DialogClose asChild>
              <Button type="button" size="sm">
                Done
              </Button>
            </DialogClose>
          </div>
        </DialogContent>
      </Dialog>
    </>
  );
}

/**
 * Build the AI insight contexts from the overview DTO. Pure (no hooks): the
 * dashboard calls it before its conditional returns so hook order never
 * changes. Aggregate, PII-free numbers only: buildInsightContext (D1) drops
 * anything non-finite and truncates series, so a prompt can only ever
 * contain values the dashboard actually shows.
 */
function buildDashboardInsightContext(
  data: OverviewDTO | undefined,
  canViewInsights: boolean,
  role: string | undefined,
): { anomalyContext: InsightContextInput; actionContext: InsightContextInput } | null {
  if (!data || !canViewInsights) return null;
  const k = data.kpis;
  const trend = data.attendanceTrend.slice(-14);
  const series = trend.map((point) => ({
    label: point.date,
    value: point.present + point.absent + point.onLeave,
  }));
  const base = {
    widgetId: "dashboard-insight",
    metricLabel: "Daily attendance (present + absent + on leave)",
    role: role ?? "HR",
    periodLabel: `last ${series.length || 1} days`,
    series,
  };
  const anomalyContext: InsightContextInput = {
    ...base,
    currentValue: series.length > 0 ? series[series.length - 1].value : undefined,
    previousValue: series.length > 1 ? series[series.length - 2].value : undefined,
  };
  const actionContext: InsightContextInput = {
    ...base,
    metricLabel: "Workspace workforce snapshot",
    currentValue: k.totalEmployees,
    previousValue: k.presentToday + k.absentToday + k.onLeaveToday,
    series: [
      { label: "Present today", value: k.presentToday },
      { label: "Absent today", value: k.absentToday },
      { label: "On leave today", value: k.onLeaveToday },
      { label: "Pending approvals", value: k.pendingApprovals },
      { label: "Open positions", value: k.openPositions },
    ],
  };
  return { anomalyContext, actionContext };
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

  // AI insight band: HR-facing roles only, and only when the dashboard
  // already shows org-wide numbers (employees:read). Employees and anyone
  // without that grant never see workspace-wide aggregates here. Declared
  // with the other plain values ABOVE the early returns; the context memo
  // below sits after them (hooks must run unconditionally, so it reads the
  // possibly-absent overview data instead of an early-return guard).
  const canViewInsights = canViewEmployees && (isOwner || hasPerm(permissions, "employees:read_all"));
  // Hook-safe insight context: reads the (possibly absent) overview data and
  // runs BEFORE every conditional return, so hook order never changes. The
  // data is only rendered once loaded, so an empty here is harmless.
  const insightContext = buildDashboardInsightContext(overview.data, canViewInsights, session?.user.role);

  if (!hasPerm(permissions, "employees:read")) {
    return (
      <>
        <PageHeader icon={LayoutGrid} animate title="Dashboard" description="Workforce overview for people managers." />
        <RestrictedState what="view the workforce dashboard" />
      </>
    );
  }

  // Only a failed FIRST load replaces the page. A failed background refresh
  // keeps the last loaded data visible with a non-blocking notice below.
  if (overview.isError && !overview.data) {
    return (
      <>
        <PageHeader icon={LayoutGrid} animate title="Dashboard" description="Workforce overview for people managers." />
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


  const onboardingSection =
    isOwner && !checklistDismissed ? (
      onboarding.isError ? (
        <InlineErrorMessage message={onboarding.error.message} error={onboarding.error} onRetry={handleOnboardingRetry} />
      ) : onboarding.isLoading ? (
        <Card className="rounded-lg p-5">
          <CardContent className="space-y-3 p-0">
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

  const quickActionProps = {
    permissions,
    features: session?.tenant.features ?? {},
    planModules: session?.planModules ?? [],
  };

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
          return <DashboardQuickActions {...quickActionProps} />;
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
        return <DashboardQuickActions {...quickActionProps} />;
      default:
        return null;
    }
  };

  const persona = dashboardPersona(session?.user.role);
  const storageRole = storageRoleFor(persona, session?.user.id);

  return (
    <div className="space-y-4">
      <PageHeader
        icon={LayoutGrid}
        animate
        title="Dashboard"
        description={`Hello, ${firstName}. Here is what is happening at ${session?.tenant.name ?? "your workspace"} today.`}
        actions={
          !loading && (
            <>
              <span className="inline-flex items-center gap-1.5 rounded-full border border-border bg-card px-2.5 py-1 text-2xs font-medium tabular-nums text-muted-foreground shadow-xs">
                <span
                  className={overview.isError ? "h-1.5 w-1.5 shrink-0 rounded-full bg-warning" : "h-1.5 w-1.5 shrink-0 rounded-full bg-success"}
                  aria-hidden="true"
                />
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
                className="h-9 w-9 max-sm:h-11 max-sm:w-11"
              >
                <RefreshCw className={overview.isFetching ? "h-4 w-4 animate-spin" : "h-4 w-4"} aria-hidden="true" />
              </Button>
            </>
          )
        }
      />
      {!loading && overview.isError && (
        <div
          role="status"
          className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-warning/30 bg-warning-subtle px-4 py-3 text-sm text-warning-foreground dark:text-warning"
        >
          <span>Refresh failed. Showing the last loaded data.</span>
          <Button type="button" variant="outline" size="sm" onClick={handleRetry} disabled={overview.isFetching}>
            Try again
          </Button>
        </div>
      )}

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
          {canViewInsights && insightContext && (
            <FadeIn delay={0.05}>
              <AIInsightPanel
                title="AI insight · workspace"
                templateKey="anomaly"
                context={insightContext.anomalyContext}
                gateway={serverInsightGateway}
              />
            </FadeIn>
          )}
        </>
      )}
    </div>
  );
}
