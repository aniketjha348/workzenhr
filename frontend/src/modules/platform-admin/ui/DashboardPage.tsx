"use client";

// Platform console dashboard — KPIs, growth + plan mix charts, recent tenants,
// recent platform activity and the latest demo requests.
import { lazy, Suspense, useCallback } from "react";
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
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { PageHeader } from "@/components/shared/PageHeader";
import { StatCard } from "@/components/shared/StatCard";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";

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

/** Small square logo chip in the tenant's brand color. */
function TenantLogoChip({ logoText, name, brandColor }: { logoText: string | null; name: string; brandColor: string }) {
  const label = logoText || name.slice(0, 2).toUpperCase();
  return (
    <span
      className="flex h-8 w-8 shrink-0 items-center justify-center rounded-md text-xs font-bold text-white"
      style={{ backgroundColor: brandColor || "#059669" }}
    >
      {label}
    </span>
  );
}

// Tier-A module columns: renders capture only module-stable refs
// (TenantLogoChip, StatusBadge, fmtDate) — no component closures.
const TENANT_COLUMNS: Column<TenantDTO>[] = [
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
  { key: "slug", header: "Address", render: (t) => <span className="text-muted-foreground">{t.slug}.workzenhr.example</span> },
  { key: "plan", header: "Plan", render: (t) => t.planName ?? "—" },
  { key: "subscriptionStatus", header: "Subscription", render: (t) => <StatusBadge value={t.subscriptionStatus} /> },
  { key: "employees", header: "Employees", render: (t) => t.employeeCount ?? 0, className: "tabular-nums" },
  { key: "createdAt", header: "Created", render: (t) => <span className="whitespace-nowrap text-muted-foreground">{fmtDate(t.createdAt)}</span> },
];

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

  if (error) {
    return <InlineErrorMessage message={(error as Error).message} onRetry={handleRetry} />;
  }

  const kpis = data?.kpis;
  const growth = data?.growth ?? [];
  const planMix = data?.planMix ?? [];
  const pieTotal = planMix.reduce((sum, p) => sum + p.count, 0);

  return (
    <>
      <PageHeader
        title="Platform dashboard"
        description="Operational snapshot across every WorkZen HR workspace."
      />

      {isLoading || !kpis ? (
        <KpiSkeleton count={5} />
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-5">
          <StatCard label="Organizations" value={kpis.totalTenants} hint={`${kpis.newThisMonth} new this month`} icon={Building2} iconClassName="text-primary" />
          <StatCard label="Active" value={kpis.activeTenants} hint={`${kpis.suspendedTenants} suspended`} icon={Activity} iconClassName="text-success" />
          <StatCard label="Employees" value={kpis.totalEmployees} hint={`${kpis.totalUsers} workspace users`} icon={Users} iconClassName="text-info" />
          <StatCard label="MRR" value={inr(kpis.mrr, { compact: true })} hint={`${inr(kpis.monthlyRevenue, { compact: true })} collected this month`} icon={Wallet} iconClassName="text-warning" />
          <StatCard label="Trials" value={kpis.trialTenants} hint="Subscriptions in trial" icon={FlaskConical} iconClassName="text-danger" />
        </div>
      )}

      <div className="grid gap-4 lg:grid-cols-3">
        <ChartCard
          title="Platform growth"
          subtitle="Cumulative organizations and employees, last 12 months"
          className="lg:col-span-2"
          height={280}
        >
          <Suspense fallback={<ChartFallback />}>
            <GradientAreaChart
              data={growth}
              xKey="month"
              xTickFormatter={monthLabel}
              tooltipLabelFormatter={(m) => monthLabel(String(m))}
              gradientId="dash"
              marginTop={4}
              marginLeft={-14}
              showLegend
              series={[
                { key: "employees", name: "Employees", color: CHART.primary },
                { key: "tenants", name: "Organizations", color: CHART.secondary },
              ]}
            />
          </Suspense>
        </ChartCard>

        <ChartCard title="Plan mix" subtitle={`${pieTotal} subscription${pieTotal === 1 ? "" : "s"} by plan`} height={280}>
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
        </ChartCard>
      </div>

      <div className="grid gap-4 lg:grid-cols-3">
        <div className="lg:col-span-2">
          <DataTable<TenantDTO>
            columns={TENANT_COLUMNS}
            rows={data?.recentTenants ?? EMPTY_TENANTS}
            loading={isLoading}
            rowKey={tenantRowKey}
            onRowClick={handleRowClick}
            emptyTitle="No organizations yet"
            emptyDescription="Provision the first workspace from the Organizations page."
          />
        </div>

        <div className="space-y-4">
          <Card className="shadow-xs">
            <CardHeader className="pb-3">
              <CardTitle className="text-sm font-medium">Recent platform activity</CardTitle>
            </CardHeader>
            <CardContent className="space-y-3">
              {isLoading ? (
                Array.from({ length: 5 }).map((_, i) => (
                  <div key={i} className="space-y-1.5">
                    <div className="h-3.5 w-full animate-pulse rounded bg-muted" />
                    <div className="h-3 w-24 animate-pulse rounded bg-muted" />
                  </div>
                ))
              ) : (data?.recentAudit ?? []).length === 0 ? (
                <p className="text-sm text-muted-foreground">No activity recorded yet.</p>
              ) : (
                (data?.recentAudit ?? []).map((a) => (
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

          <Card className="shadow-xs">
            <CardHeader className="pb-3">
              <CardTitle className="text-sm font-medium">
                Demo requests
                {data ? <span className="ml-1.5 text-xs font-normal text-muted-foreground">{data.demoRequests.total} total</span> : null}
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-3">
              {isLoading ? (
                Array.from({ length: 3 }).map((_, i) => <div key={i} className="h-10 animate-pulse rounded bg-muted" />)
              ) : (data?.demoRequests.latest ?? []).slice(0, 3).length === 0 ? (
                <p className="text-sm text-muted-foreground">No demo requests yet.</p>
              ) : (
                (data?.demoRequests.latest ?? []).slice(0, 3).map((d) => (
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
