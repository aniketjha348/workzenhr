"use client";

// Platform monitoring — service health, per-tenant resource usage, recent API
// errors and the demo-request inbox.
import { useCallback, useMemo } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Activity, AlertCircle, Clock, Database, Globe2, HardDrive, Users } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { timeAgo } from "@/shared/utils/format";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { PageHeader } from "@/components/shared/PageHeader";
import { StatCard } from "@/components/shared/StatCard";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { hasPlatformRank } from "@/shared/permissions/platform-roles";
import { usePlatformSession } from "@/modules/auth/services/session-store.client";
import { tenantAddress, useTenantBaseDomain } from "./tenant-address";

interface MonitoringPayload {
  health: {
    uptimeSeconds: number;
    dbSizeBytes: number;
    activeSessions: number;
    tenantCount: number;
    employeeCount: number;
  };
  tenantUsage: {
    tenantId: string;
    name: string;
    slug: string;
    status: string;
    employees: number;
    users: number;
    attendanceRecords: number;
    storageBytes: number;
  }[];
  recentErrors: { method: string; path: string; code: string | number; message: string; at: string }[];
  demoRequests: {
    id: string;
    name: string;
    email: string;
    company: string;
    companySize: string | null;
    message: string | null;
    createdAt: string;
    status: string;
  }[];
}

const DEMO_STATUS_OPTIONS = [
  { value: "NEW", label: "New" },
  { value: "CONTACTED", label: "Contacted" },
  { value: "CLOSED", label: "Closed" },
];

function fmtBytes(bytes: number): string {
  if (!bytes || bytes <= 0) return "0 KB";
  if (bytes < 1024 * 1024) return `${Math.max(1, Math.round(bytes / 1024))} KB`;
  if (bytes < 1024 * 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  return `${(bytes / (1024 * 1024 * 1024)).toFixed(2)} GB`;
}

function fmtUptime(seconds: number): string {
  const h = Math.floor(seconds / 3600);
  const m = Math.floor((seconds % 3600) / 60);
  if (h === 0) return `${m}m`;
  return `${h}h ${m}m`;
}

const EMPTY_TENANT_USAGE: MonitoringPayload["tenantUsage"] = [];

function tenantUsageRowKey(t: MonitoringPayload["tenantUsage"][number]) {
  return t.tenantId;
}

export default function MonitoringPage() {
  const queryClient = useQueryClient();

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ["platform", "monitoring"],
    queryFn: () => api.get<MonitoringPayload>("/api/v1/platform/monitoring"),
  });
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);
  const baseDomain = useTenantBaseDomain();
  const usageColumns = useMemo<Column<MonitoringPayload["tenantUsage"][number]>[]>(
    () => [
      {
        key: "name",
        header: "Organization",
        render: (t) => (
          <div className="min-w-0">
            <p className="truncate font-medium">{t.name}</p>
            <p className="truncate text-xs text-muted-foreground">{tenantAddress(t.slug, baseDomain)}</p>
          </div>
        ),
      },
      { key: "status", header: "Status", render: (t) => <StatusBadge value={t.status} /> },
      { key: "employees", header: "Employees", render: (t) => <span className="tabular-nums">{t.employees}</span>, className: "tabular-nums" },
      { key: "users", header: "Users", render: (t) => <span className="tabular-nums">{t.users}</span>, className: "tabular-nums" },
      { key: "attendanceRecords", header: "Attendance rows", render: (t) => <span className="tabular-nums">{t.attendanceRecords.toLocaleString("en-IN")}</span>, className: "tabular-nums" },
      { key: "storageBytes", header: "Storage", render: (t) => fmtBytes(t.storageBytes) },
    ],
    [baseDomain],
  );

  // Demo-request triage is OPERATIONS+ on the backend
  // (PlatformDemoRequestController); SUPPORT sees read-only status.
  const canTriageDemoRequests = hasPlatformRank(usePlatformSession()?.user.role, "OPERATIONS");

  const demoStatusMutation = useMutation({
    mutationFn: ({ id, status }: { id: string; status: string }) =>
      api.patch(`/api/v1/platform/demo-requests/${id}`, { status }),
    onSuccess: () => {
      toast.success("Demo request updated.");
      queryClient.invalidateQueries({ queryKey: ["platform", "monitoring"] });
      queryClient.invalidateQueries({ queryKey: ["platform", "dashboard"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const health = data?.health;

  if (error && !data) {
    return (
      <>
        <PageHeader icon={Activity} animate
          title="Monitoring"
          description="Live platform health, tenant resource usage and the demo-request pipeline."
        />
        <InlineErrorMessage message={(error as Error).message} error={error} onRetry={handleRetry} />
      </>
    );
  }

  return (
    <>
      <PageHeader
        icon={Activity}
        title="Monitoring"
        description="Live platform health, tenant resource usage and the demo-request pipeline."
      />

      {isLoading || !health ? (
        error ? (
          <InlineErrorMessage message={(error as Error).message} error={error} onRetry={handleRetry} />
        ) : (
          <KpiSkeleton count={5} className="sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-5" />
        )
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-5">
          <StatCard label="Uptime" value={fmtUptime(health.uptimeSeconds)} hint="Since last restart" icon={Clock} iconClassName="text-primary-strong" />
          <StatCard label="Database size" value={fmtBytes(health.dbSizeBytes)} hint="PostgreSQL" icon={Database} iconClassName="text-info" />
          <StatCard label="Active sessions" value={health.activeSessions} hint="Tenant + platform" icon={Users} iconClassName="text-warning" />
          <StatCard label="Tenants" value={health.tenantCount} hint="Workspaces tracked" icon={Globe2} iconClassName="text-danger" />
          <StatCard label="Employees" value={health.employeeCount} hint="Across all tenants" icon={HardDrive} iconClassName="text-success" />
        </div>
      )}

      <div className="grid gap-4 lg:grid-cols-3">
        <div className="lg:col-span-2">
          <p className="mb-2 text-sm font-medium">Tenant usage</p>
          <DataTable<MonitoringPayload["tenantUsage"][number]>
            columns={usageColumns}
            rows={data?.tenantUsage ?? EMPTY_TENANT_USAGE}
            loading={isLoading}
            rowKey={tenantUsageRowKey}
            emptyTitle="No tenants"
            emptyDescription="Tenant usage appears once workspaces are provisioned."
          />
        </div>

        <div className="space-y-4">
          <Card className="shadow-xs">
            <CardHeader className="pb-3">
              <CardTitle as="h3" className="flex items-center gap-2 text-sm font-medium">
                <AlertCircle className="h-4 w-4 text-muted-foreground" /> Recent API errors
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-3">
              {isLoading ? (
                Array.from({ length: 3 }).map((_, i) => <div key={i} className="h-10 animate-pulse rounded bg-muted" />)
              ) : (data?.recentErrors ?? []).length === 0 ? (
                <p className="text-sm text-muted-foreground">No recent errors</p>
              ) : (
                (data?.recentErrors ?? []).map((e, i) => (
                  <div key={`${e.method}-${e.path}-${i}`} className="border-b pb-3 last:border-0 last:pb-0">
                    <div className="flex items-center justify-between gap-2">
                      <code className="truncate font-mono text-xs">
                        {e.method} {e.path}
                      </code>
                      <span className="shrink-0 rounded bg-danger-subtle px-1.5 py-0.5 text-xs font-semibold text-danger dark:bg-danger-subtle dark:text-danger">
                        {e.code}
                      </span>
                    </div>
                    <p className="mt-1 text-xs text-muted-foreground">
                      {e.message} · {timeAgo(e.at)}
                    </p>
                  </div>
                ))
              )}
            </CardContent>
          </Card>

          <Card className="shadow-xs">
            <CardHeader className="pb-3">
              <CardTitle as="h3" className="text-sm font-medium">Demo requests</CardTitle>
            </CardHeader>
            <CardContent className="space-y-4">
              {isLoading ? (
                Array.from({ length: 3 }).map((_, i) => <div key={i} className="h-14 animate-pulse rounded bg-muted" />)
              ) : (data?.demoRequests ?? []).length === 0 ? (
                <p className="text-sm text-muted-foreground">No demo requests yet.</p>
              ) : (
                (data?.demoRequests ?? []).map((d) => (
                  <div key={d.id} className="space-y-1.5 border-b pb-4 last:border-0 last:pb-0">
                    <div className="flex items-start justify-between gap-3">
                      <div className="min-w-0">
                        <p className="truncate text-sm font-medium">{d.name}</p>
                        <p className="truncate text-xs text-muted-foreground">
                          {d.company}
                          {d.companySize ? ` · ${d.companySize}` : ""}
                        </p>
                        <p className="truncate text-xs text-muted-foreground">{d.email}</p>
                      </div>
                      <Select
                        value={d.status}
                        onValueChange={(status) => demoStatusMutation.mutate({ id: d.id, status })}
                        disabled={!canTriageDemoRequests || (demoStatusMutation.isPending && demoStatusMutation.variables?.id === d.id)}
                      >
                        <SelectTrigger className="h-8 w-32 shrink-0" aria-label={`Status for ${d.name}`}>
                          <SelectValue />
                        </SelectTrigger>
                        <SelectContent>
                          {DEMO_STATUS_OPTIONS.map((o) => (
                            <SelectItem key={o.value} value={o.value}>
                              {o.label}
                            </SelectItem>
                          ))}
                        </SelectContent>
                      </Select>
                    </div>
                    {d.message && <p className="text-xs leading-relaxed text-muted-foreground">{d.message}</p>}
                    <p className="text-xs text-muted-foreground">Requested {timeAgo(d.createdAt)}</p>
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
