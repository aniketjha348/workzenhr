"use client";

// Platform console dashboard — KPIs, growth + plan mix charts, recent tenants,
// recent platform activity and the latest demo requests.
import { lazy, Suspense, useCallback, useMemo } from "react";
import { useQuery } from "@tanstack/react-query";

// Recharts loads lazily with the first chart render; KPIs paint first.
const GradientAreaChart = lazy(() =>
  import("@/components/shared/Charts").then((m) => ({ default: m.GradientAreaChart })),
);
const SeriesPieChart = lazy(() =>
  import("@/components/shared/Charts").then((m) => ({ default: m.SeriesPieChart })),
);
function ChartFallback() {
  return <div className="h-full w-full animate-pulse rounded-md bg-muted/40" aria-hidden />;
}
import { Activity, Building2, FlaskConical, Users, Wallet } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { CHART, fmtDate, inr, timeAgo } from "@/shared/utils/format";
import { navigate } from "@/components/layout/router.client";
import type { AuditLogDTO, TenantDTO } from "@/modules/platform-admin/types";
import { ChartCard } from "@/components/shared/ChartCard";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { PageHeader } from "@/components/shared/PageHeader";
import { StatCard } from "@/components/shared/StatCard";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { TenantLogoChip } from "./TenantLogoChip";
import { tenantAddress, useTenantBaseDomain } from "./tenant-address";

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

export default function PlatformDashboard() {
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
          title="Platform dashboard"
          description="Operational snapshot across every WorkZen HR workspace."
        />
        <InlineErrorMessage message={(error as Error).message} onRetry={handleRetry} />
      </>
    );
  }

  const kpis = data?.kpis;
  const growth = data?.growth ?? [];
  const planMix = data?.planMix ?? [];
  const pieTotal = planMix.reduce((sum, p) => sum + p.count, 0);
  const recentAudit = (data?.recentAudit ?? []).slice(0, 5);
  const latestDemos = (data?.demoRequests.latest ?? []).slice(0, 3);

  return (
    <>
      <PageHeader
        title="Platform dashboard"
        description="Operational snapshot across every WorkZen HR workspace."
      />

      {isLoading || !kpis ? (
        <KpiSkeleton count={5} className="sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-5" />
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-5">
          <StatCard label="Organizations" value={kpis.totalTenants} hint={`${kpis.newThisMonth} new this month`} icon={Building2} tone="default" onClick={() => navigate("/admin/tenants")} />
          <StatCard label="Active" value={kpis.activeTenants} hint={`${kpis.suspendedTenants} suspended`} icon={Activity} tone="success" onClick={() => navigate("/admin/tenants")} />
          <StatCard label="Employees" value={kpis.totalEmployees} hint={`${kpis.totalUsers} workspace users`} icon={Users} tone="info" onClick={() => navigate("/admin/monitoring")} />
          <StatCard label="MRR" value={inr(kpis.mrr, { compact: true })} hint={`${inr(kpis.monthlyRevenue, { compact: true })} collected this month`} icon={Wallet} tone="warning" onClick={() => navigate("/admin/tenants")} />
          <StatCard label="Trials" value={kpis.trialTenants} hint="Subscriptions in trial" icon={FlaskConical} tone="info" onClick={() => navigate("/admin/tenants")} />
        </div>
      )}

      <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
        <ChartCard
          title="Platform growth"
          headingLevel="h2"
          subtitle="Cumulative organizations and employees, last 12 months"
          className="md:col-span-2"
          height={280}
          aria-label="Area chart showing cumulative organizations and employees over the last 12 months"
        >
          {isLoading ? (
            <ChartFallback />
          ) : growth.length === 0 ? (
            <EmptyState title="No growth history yet" description="Organization and headcount trends will populate over time." className="h-full border-0 bg-transparent" />
          ) : (
            <>
              <Suspense fallback={<ChartFallback />}>
                <GradientAreaChart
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
              <div className="sr-only">
                <table>
                  <caption>Platform growth over the last 12 months</caption>
                  <thead>
                    <tr>
                      <th scope="col">Month</th>
                      <th scope="col">Employees</th>
                      <th scope="col">Organizations</th>
                    </tr>
                  </thead>
                  <tbody>
                    {growth.map((g) => (
                      <tr key={g.month}>
                        <td>{monthLabel(g.month)}</td>
                        <td>{g.employees}</td>
                        <td>{g.tenants}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </>
          )}
        </ChartCard>

        <ChartCard
          title="Plan mix"
          headingLevel="h2"
          subtitle={`${pieTotal} subscription${pieTotal === 1 ? "" : "s"} by plan`}
          className="md:col-span-2 lg:col-span-1"
          height={280}
          aria-label="Donut chart showing workspace subscriptions broken down by plan"
        >
          {isLoading ? (
            <ChartFallback />
          ) : planMix.length === 0 ? (
            <EmptyState title="No subscriptions yet" description="Plan mix appears once workspaces subscribe." className="h-full border-0 bg-transparent" />
          ) : (
            <>
              <Suspense fallback={<ChartFallback />}>
                <SeriesPieChart
                  data={planMix}
                  dataKey="count"
                  nameKey="planName"
                  innerRadius="55%"
                  outerRadius="78%"
                  showLegend
                />
              </Suspense>
              <div className="sr-only">
                <table>
                  <caption>Subscriptions by plan</caption>
                  <thead>
                    <tr>
                      <th scope="col">Plan</th>
                      <th scope="col">Workspaces</th>
                    </tr>
                  </thead>
                  <tbody>
                    {planMix.map((p) => (
                      <tr key={p.planKey}>
                        <td>{p.planName}</td>
                        <td>{p.count}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </>
          )}
        </ChartCard>
      </div>

      <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
        <Card className="md:col-span-2">
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-3">
            <div>
              <CardTitle as="h2" className="text-sm font-semibold">Recent organizations</CardTitle>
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

        <div className="space-y-4 md:col-span-2 lg:col-span-1">
          <Card>
            <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-3">
              <CardTitle as="h2" className="text-sm font-semibold">Recent platform activity</CardTitle>
              <Button type="button" variant="link" size="sm" data-compact="" className="h-auto p-0 text-xs" onClick={() => navigate("/admin/audit-logs")}>
                View audit logs
              </Button>
            </CardHeader>
            <CardContent className="space-y-3">
              {isLoading ? (
                Array.from({ length: 5 }).map((_, i) => (
                  <div key={i} className="space-y-1.5">
                    <div className="h-3.5 w-full animate-pulse rounded bg-muted" />
                    <div className="h-3 w-24 animate-pulse rounded bg-muted" />
                  </div>
                ))
              ) : recentAudit.length === 0 ? (
                <p className="text-sm text-muted-foreground">No activity recorded yet.</p>
              ) : (
                recentAudit.map((a) => (
                  <div key={a.id} className="border-b pb-3 last:border-0 last:pb-0">
                    <p className="text-sm leading-snug">{a.summary}</p>
                    <p className="mt-1 text-xs text-muted-foreground">
                      {a.actorEmail} · {timeAgo(a.createdAt)}
                    </p>
                  </div>
                ))
              )}
            </CardContent>
          </Card>

          <Card>
            <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-3">
              <CardTitle as="h2" className="text-sm font-semibold">
                Demo requests
                {data ? <span className="ml-1.5 text-xs font-normal text-muted-foreground">{data.demoRequests.total} total</span> : null}
              </CardTitle>
              <Button type="button" variant="link" size="sm" data-compact="" className="h-auto p-0 text-xs" onClick={() => navigate("/admin/monitoring")}>
                Manage
              </Button>
            </CardHeader>
            <CardContent className="space-y-3">
              {isLoading ? (
                Array.from({ length: 3 }).map((_, i) => <div key={i} className="h-10 animate-pulse rounded bg-muted" />)
              ) : latestDemos.length === 0 ? (
                <p className="text-sm text-muted-foreground">No demo requests yet.</p>
              ) : (
                latestDemos.map((d) => (
                  <div key={d.id} className="flex items-start justify-between gap-3 border-b pb-3 last:border-0 last:pb-0">
                    <div className="min-w-0">
                      <p className="truncate text-sm font-medium">{d.name}</p>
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
      </div>
    </>
  );
}
