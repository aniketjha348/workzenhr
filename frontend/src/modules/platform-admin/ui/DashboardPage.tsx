"use client";

// Platform console dashboard — replicated from the ERP Platform Admin
// DashboardPage layout pattern: welcome header with primary CTA, rounded-2xl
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
import { FadeIn, StaggerContainer, StaggerItem } from "@/components/shared/Motion";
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
    <div className="flex h-full flex-col rounded-lg border border-border bg-card p-4 text-left shadow-xs transition-all duration-200 hover:-translate-y-0.5 hover:border-primary/25 hover:shadow-md">
      <div className="mb-2.5 flex items-center justify-between gap-2.5">
        <span className="truncate text-xs font-semibold text-muted-foreground">{title}</span>
        <span
          className={cn(
            "flex h-9 w-9 shrink-0 items-center justify-center rounded-full ring-1 ring-inset ring-black/5 dark:ring-white/10",
            VARIANT_ICON[variant],
          )}
        >
          <Icon className="h-4.5 w-4.5" aria-hidden="true" />
        </span>
      </div>
      <div className="mb-1.5 text-xl font-semibold tabular-nums tracking-tight text-foreground">{value}</div>
      <div className="mt-auto flex items-center gap-1.5">
        <span className="truncate rounded-full bg-muted px-2.5 py-0.5 text-[11px] font-medium text-muted-foreground">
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
      className="group flex items-start gap-4 rounded-2xl border border-border bg-card p-4 transition-all duration-200 hover:-translate-y-0.5 hover:border-primary/25 hover:shadow-md focus-visible:outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
    >
      <div className={cn("flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl transition-transform group-hover:scale-105", tint)}>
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

  const { data, isLoading, error, refetch } = useQuery({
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
      { key: "employees", header: "Employees", render: (t) => t.employeeCount ?? 0, className: "tabular-nums" },
      { key: "createdAt", header: "Created", render: (t) => <span className="whitespace-nowrap text-muted-foreground">{fmtDate(t.createdAt)}</span> },
    ],
    [baseDomain],
  );

  if (error) {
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
    <div className="space-y-6">
      {/* ERP Admin welcome header + primary CTA */}
      <FadeIn y={6} duration={0.3}>
        <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <h1 className="text-3xl font-extrabold tracking-tight text-foreground sm:text-4xl">
              Welcome back, {adminName}
            </h1>
            <p className="mt-2 text-base font-medium text-muted-foreground">
              Here&apos;s what&apos;s happening across your platform today.
            </p>
          </div>
          {canCreateTenant && (
            <Button
              type="button"
              size="lg"
              onClick={() => navigate("/admin/tenants?action=new")}
              className="w-fit rounded-lg px-6 font-bold shadow-lg shadow-primary/20 transition-all hover:shadow-xl hover:shadow-primary/30"
            >
              <Plus className="h-5 w-5" strokeWidth={2.5} aria-hidden="true" />
              New organization
            </Button>
          )}
        </div>
      </FadeIn>

      {/* ERP StatsCard KPI grid */}
      {isLoading || !kpis ? (
        <div
          role="status"
          aria-label="Loading metrics"
          aria-busy="true"
          className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-5"
        >
          {Array.from({ length: 5 }).map((_, i) => (
            <div key={i} className="rounded-2xl border border-border bg-card p-6">
              <div className="mb-4 flex items-center justify-between">
                <Skeleton className="h-4 w-24" />
                <Skeleton className="h-11 w-11 rounded-full" />
              </div>
              <Skeleton className="mb-3 h-7 w-20" />
              <Skeleton className="h-5 w-28 rounded-full" />
            </div>
          ))}
        </div>
      ) : (
        <StaggerContainer
          staggerDelay={0.07}
          className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-5"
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

      {/* ERP Main Content Grid: 2/3 Recent Activity + 1/3 Quick Actions */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
        <Card className="rounded-2xl border-border bg-card shadow-xs lg:col-span-2">
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-3">
            <CardTitle as="h2" className="text-lg font-semibold text-foreground">
              Recent Activity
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

        <Card className="rounded-2xl border-border bg-card shadow-xs">
          <CardHeader className="pb-3">
            <CardTitle as="h2" className="text-lg font-semibold text-foreground">
              Quick Actions
            </CardTitle>
          </CardHeader>
          <CardContent className="space-y-3">
            <QuickActionTile
              icon={canCreateTenant ? Plus : Building2}
              title={canCreateTenant ? "Create Organization" : "View Organizations"}
              description={canCreateTenant ? "Add a new tenant workspace" : "Browse active tenant workspaces"}
              to={canCreateTenant ? "/admin/tenants?action=new" : "/admin/tenants"}
              tint="bg-primary/10 text-primary-strong ring-1 ring-primary/15"
            />
            {canManageUsers && (
              <QuickActionTile
                icon={Users}
                title="Manage Users"
                description="Add or modify platform operators"
                to="/admin/users"
                tint="bg-info-subtle text-info ring-1 ring-info/20"
              />
            )}
            <QuickActionTile
              icon={Activity}
              title="System Monitoring"
              description="Review health and demo requests"
              to="/admin/monitoring"
              tint="bg-success-subtle text-success ring-1 ring-success/20"
            />
            <QuickActionTile
              icon={Settings}
              title="Platform Settings"
              description="Configure branding and modules"
              to="/admin/settings"
              tint="bg-warning-subtle text-warning-foreground dark:text-warning ring-1 ring-warning/20"
            />
          </CardContent>
        </Card>
      </div>

      {/* Growth & Plan Mix Charts */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
        <ChartCard
          title="Platform growth"
          headingLevel="h2"
          subtitle="Cumulative organizations and employees, last 12 months"
          className="rounded-2xl lg:col-span-2"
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
          className="rounded-2xl"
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
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
        <Card className="rounded-2xl border-border bg-card shadow-xs lg:col-span-2">
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-3">
            <div>
              <CardTitle as="h2" className="text-lg font-semibold text-foreground">
                Recent organizations
              </CardTitle>
              <p className="mt-1 text-xs text-muted-foreground">Latest provisioned workspaces</p>
            </div>
            <Button type="button" variant="link" size="sm" data-compact="" className="h-auto p-0 text-xs" onClick={() => navigate("/admin/tenants")}>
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

        <Card className="rounded-2xl border-border bg-card shadow-xs">
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-3">
            <CardTitle as="h2" className="text-lg font-semibold text-foreground">
              Demo requests
              {data ? (
                <span className="ml-2 text-xs font-normal text-muted-foreground">{data.demoRequests.total} total</span>
              ) : null}
            </CardTitle>
            <Button type="button" variant="link" size="sm" data-compact="" className="h-auto p-0 text-xs" onClick={() => navigate("/admin/monitoring")}>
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
      <Card className="glass rounded-2xl p-6 shadow-xs">
        <div className="flex flex-col gap-4 md:flex-row md:items-center md:justify-between">
          <div className="flex items-center gap-4">
            <div className="rounded-lg bg-success-subtle p-3">
              <Server className="h-6 w-6 text-success" aria-hidden="true" />
            </div>
            <div>
              <h2 className="font-semibold text-foreground">Platform Status</h2>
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
            <Badge variant="outline" className="border-success/25 bg-success-subtle px-3 py-1 text-xs font-semibold text-success">
              <span className="flex items-center gap-1.5">
                <span className="h-2 w-2 rounded-full bg-success" aria-hidden="true" />
                Live
              </span>
            </Badge>
          </div>
        </div>
      </Card>
    </div>
  );
}
