"use client";

// Platform console dashboard — replicated from the ERP Platform Admin
// DashboardPage layout pattern: welcome header with primary CTA, rounded-lg
// KPI cards with circular tinted icon chips, 2/3 recent activity + 1/3 quick
// actions grid, growth + plan mix charts, recent organizations + demo requests,
// and bottom glass platform status summary bar (all real WorkZen API data).
import { lazy, memo, Suspense, useCallback, useMemo, type ReactNode } from "react";
import { useQuery } from "@tanstack/react-query";
import {
  Activity,
  ArrowRight,
  Building2,
  FlaskConical,
  LayoutDashboard,
  Plus,
  RefreshCw,
  Server,
  Settings,
  Users,
  Wallet,
  type LucideIcon,
} from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPlatformRank } from "@/shared/permissions/permissions";
import { CHART, fmtDate, inr, timeAgo } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";
import { Link, navigate } from "@/components/layout/router.client";
import { usePlatformSession } from "@/modules/auth/services/session-store.client";
import type { AuditLogDTO, TenantDTO } from "@/modules/platform-admin/types";
import { ChartCard } from "@/components/shared/ChartCard";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { StaggerContainer, StaggerItem } from "@/components/shared/Motion";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { PageHeader } from "@/components/shared/PageHeader";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { TenantLogoChip } from "./TenantLogoChip";
import { tenantAddress, useTenantBaseDomain } from "./tenant-address";

// Recharts loads lazily with the first chart render; KPIs paint first.
const GradientAreaChart = lazy(() =>
  import("@/components/shared/Charts").then((m) => ({ default: m.GradientAreaChart })),
);
const SeriesPieChart = lazy(() =>
  import("@/components/shared/Charts").then((m) => ({ default: m.SeriesPieChart })),
);

function ChartFallback() {
  return <div className="h-full w-full animate-pulse rounded-lg bg-muted/40" aria-hidden />;
}

const MONTH_LABELS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];

interface DashboardPayload {
  kpis: {
    totalTenants: number;
    activeTenants: number;
    suspendedTenants: number;
    trialTenants: number;
    totalEmployees: number;
    totalUsers: number;
    mrr: number;
    monthlyRevenue: number;
    newThisMonth: number;
  };
  growth: { month: string; tenants: number; employees: number }[];
  planMix: { planKey: string; planName: string; count: number }[];
  recentTenants: TenantDTO[];
  recentAudit: AuditLogDTO[];
  demoRequests: {
    total: number;
    latest: { id: string; name: string; email: string; company: string; status: string; createdAt: string }[];
  };
}

function monthLabel(month: string): string {
  const [, m] = month.split("-");
  const idx = Number(m) - 1;
  return MONTH_LABELS[idx] ?? month;
}

const EMPTY_TENANTS: TenantDTO[] = [];

function tenantRowKey(t: TenantDTO) {
  return t.id;
}

const VARIANT_ICON: Record<"default" | "primary" | "success" | "warning" | "info", string> = {
  default: "bg-muted text-muted-foreground",
  primary: "bg-primary/10 text-primary-strong",
  success: "bg-success-subtle text-success",
  warning: "bg-warning-subtle text-warning-foreground dark:text-warning",
  info: "bg-info-subtle text-info",
};

const ErpStatsCard = memo(function ErpStatsCard({
  title,
  value,
  hint,
  icon: Icon,
  variant = "default",
  onClick,
}: {
  title: string;
  value: ReactNode;
  hint: string;
  icon: LucideIcon;
  variant?: "default" | "primary" | "success" | "warning" | "info";
  onClick?: () => void;
}) {
  const content = (
    <div className="flex h-full flex-col rounded-lg border border-border bg-card p-3 text-left shadow-xs transition-[color,background-color,border-color,box-shadow,transform] duration-200 hover:-translate-y-0.5 hover:border-primary/25 hover:shadow-pop sm:p-4">
      <div className="mb-2.5 flex items-center justify-between gap-2.5">
        <span className="truncate text-compact font-medium text-muted-foreground">{title}</span>
        <span
          className={cn(
            "flex h-8 w-8 shrink-0 items-center justify-center rounded-full ring-1 ring-inset ring-black/5 dark:ring-white/10 sm:h-9 sm:w-9",
            VARIANT_ICON[variant],
          )}
        >
          <Icon className="h-4.5 w-4.5" aria-hidden="true" />
        </span>
      </div>
      <div className="mb-1.5 text-lg font-semibold tabular-nums tracking-tight text-foreground sm:text-xl">{value}</div>
      <div className="mt-auto flex items-center gap-1.5">
        <span className="truncate rounded-full bg-muted px-2.5 py-0.5 text-2xs font-medium text-muted-foreground">
          {hint}
        </span>
      </div>
    </div>
  );

  if (!onClick) return content;
  return (
    <button
      type="button"
      data-no-press=""
      onClick={onClick}
      className="block h-full w-full rounded-lg text-left outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
    >
      {content}
    </button>
  );
});

const QuickActionTile = memo(function QuickActionTile({
  icon: Icon,
  title,
  description,
  to,
  tint,
}: {
  icon: LucideIcon;
  title: string;
  description: string;
  to: string;
  tint: string;
}) {
  return (
    <Link
      to={to}
      className="group flex items-start gap-4 rounded-lg border border-border bg-card p-4 transition-[color,background-color,border-color,box-shadow,transform] duration-200 hover:-translate-y-0.5 hover:border-primary/25 hover:shadow-pop focus-visible:outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
    >
      <div className={cn("flex h-11 w-11 shrink-0 items-center justify-center rounded-lg transition-transform group-hover:scale-105", tint)}>
        <Icon className="h-5 w-5" aria-hidden="true" />
      </div>
      <div className="min-w-0">
        <p className="text-sm font-bold text-foreground transition-colors group-hover:text-primary-strong">{title}</p>
        <p className="mt-0.5 text-xs font-medium text-muted-foreground">{description}</p>
      </div>
    </Link>
  );
});

export default function PlatformDashboard() {
  const session = usePlatformSession();
  const role = session?.user.role;
  const canCreateTenant = hasPlatformRank(role, "OPERATIONS");
  const canManageUsers = hasPlatformRank(role, "SUPER_ADMIN");
  const adminName = (session?.user.name ?? "Admin").split(" ")[0];

  const { data, isLoading, isFetching, error, refetch } = useQuery({
    queryKey: ["platform", "dashboard"],
    queryFn: () => api.get<DashboardPayload>("/api/v1/platform/dashboard"),
  });
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);
  const handleRowClick = useCallback((t: TenantDTO) => {
    navigate(`/admin/tenants/${t.id}`);
  }, []);
  const baseDomain = useTenantBaseDomain();
  const tenantColumns = useMemo<Column<TenantDTO>[]>(
    () => [
      {
        key: "name",
        header: "Organization",
        render: (t) => (
          <div className="flex items-center gap-2.5">
            <TenantLogoChip logoText={t.logoText} name={t.name} brandColor={t.brandColor} />
            <span className="font-medium">{t.name}</span>
          </div>
        ),
      },
      { key: "slug", header: "Address", render: (t) => <span className="text-muted-foreground">{tenantAddress(t.slug, baseDomain)}</span> },
      { key: "plan", header: "Plan", render: (t) => t.planName ?? "—" },
      { key: "subscriptionStatus", header: "Subscription", render: (t) => <StatusBadge value={t.subscriptionStatus} /> },
      { key: "employees", header: "Employees", render: (t) => t.employeeCount ?? 0, className: "text-right tabular-nums" },
      { key: "createdAt", header: "Created", render: (t) => <span className="whitespace-nowrap text-muted-foreground">{fmtDate(t.createdAt)}</span> },
    ],
    [baseDomain],
  );

  // Only a failed FIRST load replaces the page; a failed manual refresh keeps
  // the last loaded snapshot and shows a non-blocking notice instead.
  if (error && !data) {
    return (
      <>
        <PageHeader
          icon={LayoutDashboard}
          animate
          title="Platform dashboard"
          description="Operational snapshot across every WorkZen HR workspace."
        />
        <InlineErrorMessage message={(error as Error).message} error={error} onRetry={handleRetry} />
      </>
    );
  }

  const kpis = data?.kpis;
  const growth = data?.growth ?? [];
  const planMix = data?.planMix ?? [];
  const pieTotal = planMix.reduce((sum, p) => sum + p.count, 0);
  const recentAudit = (data?.recentAudit ?? []).slice(0, 6);
  const latestDemos = (data?.demoRequests.latest ?? []).slice(0, 4);

  return (
    <div className="space-y-4">
      <PageHeader
        icon={LayoutDashboard}
        animate
        title="Platform dashboard"
        description={`Welcome back, ${adminName}. Here's what's happening across every workspace today.`}
        actions={
          <>
            <Button
              type="button"
              variant="outline"
              size="icon"
              onClick={handleRetry}
              disabled={isFetching}
              aria-label="Refresh dashboard"
              title="Refresh dashboard"
              className="h-9 w-9 rounded-lg max-sm:h-11 max-sm:w-11"
            >
              <RefreshCw
                className={cn("h-4 w-4", isFetching && "animate-spin")}
                aria-hidden="true"
              />
            </Button>
            {canCreateTenant && (
              <Button
                type="button"
                onClick={() => navigate("/admin/tenants?action=new")}
                className="rounded-lg font-semibold shadow-xs"
              >
                <Plus className="h-4 w-4" strokeWidth={2.5} aria-hidden="true" />
                New organization
              </Button>
            )}
          </>
        }
      />

      {error && (
        <div
          role="alert"
          className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-warning/30 bg-warning-subtle px-4 py-3 text-sm text-warning-foreground dark:text-warning"
        >
          <span>Couldn&apos;t refresh. Showing the last loaded data.</span>
          <Button
            type="button"
            variant="outline"
            size="sm"
            onClick={handleRetry}
            disabled={isFetching}
          >
            Try again
          </Button>
        </div>
      )}

      {/* ERP StatsCard KPI grid */}
      {isLoading || !kpis ? (
        <div
          role="status"
          aria-label="Loading metrics"
          aria-busy="true"
          className="grid grid-cols-1 gap-3 min-[360px]:grid-cols-2 sm:gap-4 lg:grid-cols-3 xl:grid-cols-5"
        >
          {Array.from({ length: 5 }).map((_, i) => (
            <div key={i} className="rounded-lg border border-border bg-card p-3 shadow-xs sm:p-4">
              <div className="mb-2.5 flex items-center justify-between gap-2">
                <Skeleton className="h-3.5 w-20 sm:w-24" />
                <Skeleton className="h-8 w-8 rounded-full sm:h-9 sm:w-9" />
              </div>
              <Skeleton className="mb-2 h-6 w-16" />
              <Skeleton className="h-4 w-20 rounded-full sm:w-24" />
            </div>
          ))}
        </div>
      ) : (
        <StaggerContainer
          staggerDelay={0.07}
          className="grid grid-cols-1 gap-3 min-[360px]:grid-cols-2 sm:gap-4 lg:grid-cols-3 xl:grid-cols-5"
        >
          <StaggerItem>
            <ErpStatsCard
              title="Total tenants"
              value={kpis.totalTenants}
              hint={`${kpis.newThisMonth} new this month`}
              icon={Building2}
              variant="primary"
              onClick={() => navigate("/admin/tenants")}
            />
          </StaggerItem>
          <StaggerItem>
            <ErpStatsCard
              title="Active"
              value={kpis.activeTenants}
              hint={`${kpis.suspendedTenants} suspended`}
              icon={Activity}
              variant="success"
              onClick={() => navigate("/admin/tenants")}
            />
          </StaggerItem>
          <StaggerItem>
            <ErpStatsCard
              title="Employees"
              value={kpis.totalEmployees}
              hint={`${kpis.totalUsers} workspace users`}
              icon={Users}
              variant="info"
              onClick={() => navigate("/admin/monitoring")}
            />
          </StaggerItem>
          <StaggerItem>
            <ErpStatsCard
              title="MRR"
              value={inr(kpis.mrr, { compact: true })}
              hint={`${inr(kpis.monthlyRevenue, { compact: true })} this month`}
              icon={Wallet}
              variant="warning"
              onClick={() => navigate("/admin/billing")}
            />
          </StaggerItem>
          <StaggerItem>
            <ErpStatsCard
              title="Trials"
              value={kpis.trialTenants}
              hint="Subscriptions in trial"
              icon={FlaskConical}
              variant="default"
              onClick={() => navigate("/admin/subscriptions")}
            />
          </StaggerItem>
        </StaggerContainer>
      )}

      {/* ERP Main Content Grid: 2/3 Recent activity + 1/3 Quick actions */}
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-3">
        <Card className="gap-0 rounded-lg border-border bg-card shadow-xs lg:col-span-2">
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-4">
            <CardTitle as="h2" className="text-base font-semibold text-foreground">
              Recent activity
            </CardTitle>
            <Badge variant="outline" className="rounded-full bg-info-subtle px-2.5 py-0.5 text-xs font-medium text-info border-info/20">
              {recentAudit.length} recent
            </Badge>
          </CardHeader>
          <CardContent>
            {isLoading ? (
              <div className="space-y-4 py-2">
                {Array.from({ length: 5 }).map((_, i) => (
                  <div key={i} className="flex items-start gap-4">
                    <Skeleton className="h-10 w-10 shrink-0 rounded-lg" />
                    <div className="flex-1 space-y-2">
                      <Skeleton className="h-4 w-3/4" />
                      <Skeleton className="h-3 w-1/3" />
                    </div>
                  </div>
                ))}
              </div>
            ) : recentAudit.length === 0 ? (
              <div className="py-10 text-center text-sm text-muted-foreground">No recent activity</div>
            ) : (
              <div>
                {recentAudit.map((a) => (
                  <div
                    key={a.id}
                    className="group flex items-start gap-4 border-b border-border/50 py-3.5 last:border-0"
                  >
                    <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-muted/60 text-muted-foreground transition-colors duration-200 group-hover:bg-primary/10 group-hover:text-primary-strong">
                      <Activity className="h-[18px] w-[18px]" aria-hidden="true" />
                    </div>
                    <div className="min-w-0 flex-1">
                      <p className="text-sm font-semibold text-foreground">{a.summary}</p>
                      <p className="mt-0.5 text-xs font-medium text-muted-foreground">
                        {a.actorEmail} · {timeAgo(a.createdAt)}
                      </p>
                    </div>
                  </div>
                ))}
              </div>
            )}
            <Link
              to="/admin/audit-logs"
              className="mt-4 flex items-center justify-center gap-2 text-sm font-medium text-primary-strong transition-colors hover:underline"
            >
              View all activity
              <ArrowRight className="h-4 w-4" aria-hidden="true" />
            </Link>
          </CardContent>
        </Card>

        <Card className="gap-0 rounded-lg border-border bg-card shadow-xs">
          <CardHeader className="pb-4">
            <CardTitle as="h2" className="text-base font-semibold text-foreground">
              Quick actions
            </CardTitle>
          </CardHeader>
          <CardContent className="space-y-3">
            <QuickActionTile
              icon={Wallet}
              title="Plans & billing"
              description="Review subscriptions and invoices"
              to="/admin/billing"
              tint="bg-primary/10 text-primary-strong ring-1 ring-primary/15"
            />
            {canManageUsers && (
              <QuickActionTile
                icon={Users}
                title="Manage users"
                description="Add or modify platform operators"
                to="/admin/users"
                tint="bg-info-subtle text-info ring-1 ring-info/20"
              />
            )}
            <QuickActionTile
              icon={Activity}
              title="System monitoring"
              description="Review health and demo requests"
              to="/admin/monitoring"
              tint="bg-success-subtle text-success ring-1 ring-success/20"
            />
            <QuickActionTile
              icon={Settings}
              title="Platform settings"
              description="Configure branding and modules"
              to="/admin/settings"
              tint="bg-warning-subtle text-warning-foreground dark:text-warning ring-1 ring-warning/20"
            />
          </CardContent>
        </Card>
      </div>

      {/* Growth & Plan Mix Charts */}
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-3">
        <ChartCard
          title="Platform growth"
          headingLevel="h2"
          subtitle="Cumulative organizations and employees, last 12 months"
          className="rounded-lg lg:col-span-2"
          height={280}
          aria-label="Area chart showing cumulative organizations and employees over the last 12 months"
        >
          {isLoading ? (
            <ChartFallback />
          ) : growth.length === 0 ? (
            <EmptyState
              title="No growth history yet"
              description="Organization and headcount trends will populate over time."
              className="h-full border-0 bg-transparent"
            />
          ) : (
            <Suspense fallback={<ChartFallback />}>
              <GradientAreaChart
                label="Platform growth, last 12 months"
                description="Cumulative organizations and employees over the last 12 months."
                xLabel="Month"
                data={growth}
                xKey="month"
                xTickFormatter={monthLabel}
                tooltipLabelFormatter={(m) => monthLabel(String(m))}
                gradientId="dash"
                marginTop={4}
                marginLeft={0}
                yWidth={48}
                showLegend
                series={[
                  { key: "employees", name: "Employees", color: CHART.primary },
                  { key: "tenants", name: "Organizations", color: CHART.secondary },
                ]}
              />
            </Suspense>
          )}
        </ChartCard>

        <ChartCard
          title="Plan mix"
          headingLevel="h2"
          subtitle={`${pieTotal} subscription${pieTotal === 1 ? "" : "s"} by plan`}
          className="rounded-lg"
          height={280}
          aria-label="Donut chart showing workspace subscriptions broken down by plan"
        >
          {isLoading ? (
            <ChartFallback />
          ) : planMix.length === 0 ? (
            <EmptyState
              title="No subscriptions yet"
              description="Plan mix appears once workspaces subscribe."
              className="h-full border-0 bg-transparent"
            />
          ) : (
            <Suspense fallback={<ChartFallback />}>
              <SeriesPieChart
                label="Plan mix"
                description={`${pieTotal} workspace subscription${pieTotal === 1 ? "" : "s"} by plan.`}
                xLabel="Plan"
                valueLabel="Workspaces"
                data={planMix}
                dataKey="count"
                nameKey="planName"
                innerRadius="55%"
                outerRadius="78%"
                showLegend
              />
            </Suspense>
          )}
        </ChartCard>
      </div>

      {/* Recent Organizations & Demo Requests */}
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-3">
        <Card className="gap-0 rounded-lg border-border bg-card shadow-xs lg:col-span-2">
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-4">
            <div>
              <CardTitle as="h2" className="text-base font-semibold text-foreground">
                Recent organizations
              </CardTitle>
              <p className="mt-0.5 text-xs text-muted-foreground">Latest provisioned workspaces</p>
            </div>
            <Button type="button" variant="link" size="sm" className="text-xs max-sm:min-h-11" onClick={() => navigate("/admin/tenants")}>
              View all
            </Button>
          </CardHeader>
          <CardContent>
            <DataTable<TenantDTO>
              columns={tenantColumns}
              rows={data?.recentTenants ?? EMPTY_TENANTS}
              loading={isLoading}
              rowKey={tenantRowKey}
              onRowClick={handleRowClick}
              emptyTitle="No organizations yet"
              emptyDescription="Provision the first workspace from the Organizations page."
              compact
            />
          </CardContent>
        </Card>

        <Card className="gap-0 rounded-lg border-border bg-card shadow-xs">
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-4">
            <CardTitle as="h2" className="text-base font-semibold text-foreground">
              Demo requests
              {data ? (
                <span className="ml-2 text-xs font-normal text-muted-foreground">{data.demoRequests.total} total</span>
              ) : null}
            </CardTitle>
            <Button type="button" variant="link" size="sm" className="text-xs max-sm:min-h-11" onClick={() => navigate("/admin/monitoring")}>
              Manage
            </Button>
          </CardHeader>
          <CardContent className="space-y-3">
            {isLoading ? (
              Array.from({ length: 3 }).map((_, i) => <Skeleton key={i} className="h-12 w-full rounded-lg" />)
            ) : latestDemos.length === 0 ? (
              <p className="py-6 text-center text-sm text-muted-foreground">No demo requests yet.</p>
            ) : (
              latestDemos.map((d) => (
                <div
                  key={d.id}
                  className="flex items-start justify-between gap-3 rounded-lg border border-border/60 bg-muted/30 p-3"
                >
                  <div className="min-w-0">
                    <p className="truncate text-sm font-semibold text-foreground">{d.name}</p>
                    <p className="truncate text-xs text-muted-foreground">
                      {d.company} · {d.email}
                    </p>
                  </div>
                  <StatusBadge value={d.status} />
                </div>
              ))
            )}
          </CardContent>
        </Card>
      </div>

      {/* ERP Admin bottom glass status bar (real live counts only) */}
      <Card className="glass rounded-lg p-5 shadow-xs">
        <div className="flex flex-col gap-4 md:flex-row md:items-center md:justify-between">
          <div className="flex items-center gap-4">
            <div className="rounded-lg bg-success-subtle p-3">
              <Server className="h-6 w-6 text-success" aria-hidden="true" />
            </div>
            <div>
              <h2 className="font-semibold text-foreground">Platform status</h2>
              <p className="text-sm text-muted-foreground">Live workspace &amp; account counts</p>
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-6">
            <div className="text-center">
              <p className="text-xs text-muted-foreground">Active tenants</p>
              <p className="font-semibold tabular-nums text-success">{kpis ? kpis.activeTenants : "—"}</p>
            </div>
            <div className="text-center">
              <p className="text-xs text-muted-foreground">Suspended</p>
              <p className="font-semibold tabular-nums text-foreground">{kpis ? kpis.suspendedTenants : "—"}</p>
            </div>
            <div className="text-center">
              <p className="text-xs text-muted-foreground">Workspace users</p>
              <p className="font-semibold tabular-nums text-foreground">{kpis ? kpis.totalUsers : "—"}</p>
            </div>
            {kpis ? (
              <Badge variant="outline" className="border-success/25 bg-success-subtle px-3 py-1 text-xs font-semibold text-success">
                <span className="flex items-center gap-1.5">
                  <span className="h-2 w-2 rounded-full bg-success" aria-hidden="true" />
                  Live
                </span>
              </Badge>
            ) : (
              <Badge variant="outline" className="border-border bg-muted px-3 py-1 text-xs font-semibold text-muted-foreground">
                <span className="flex items-center gap-1.5">
                  <span className="h-2 w-2 animate-pulse rounded-full bg-muted-foreground" aria-hidden="true" />
                  Loading
                </span>
              </Badge>
            )}
          </div>
        </div>
      </Card>
    </div>
  );
}
