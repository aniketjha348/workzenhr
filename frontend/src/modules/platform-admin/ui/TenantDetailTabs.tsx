"use client";

// Tenant detail tabs — identity band plus overview (KPIs, subscription,
// latest payments), payments, users and activity tab panels.
import { History } from "lucide-react";
import { fmtDate, fmtDateTime, timeAgo } from "@/shared/utils/format";
import type { PaymentDTO, SubscriptionDTO } from "@/modules/billing/types";
import type { AuditLogDTO, TenantDTO, TenantUserDTO } from "@/modules/platform-admin/types";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { StatCard } from "@/components/shared/StatCard";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";

const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];

export function fmtBytes(bytes: number): string {
  if (!bytes || bytes <= 0) return "0 KB";
  if (bytes < 1024 * 1024) return `${Math.max(1, Math.round(bytes / 1024))} KB`;
  if (bytes < 1024 * 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  return `${(bytes / (1024 * 1024 * 1024)).toFixed(2)} GB`;
}

export function periodLabel(month: number, year: number): string {
  return `${MONTHS[month - 1] ?? month} ${year}`;
}

function statusWord(value: string): string {
  return value === "MONTHLY" ? "Monthly" : value === "YEARLY" ? "Yearly" : value;
}

/** Small square logo chip in the tenant's brand color. */
function TenantLogoChip({ logoText, name, brandColor }: { logoText: string | null; name: string; brandColor: string }) {
  const label = logoText || name.slice(0, 2).toUpperCase();
  return (
    <span
      className="flex h-11 w-11 shrink-0 items-center justify-center rounded-lg text-sm font-bold text-white"
      style={{ backgroundColor: brandColor || "#059669" }}
    >
      {label}
    </span>
  );
}

// Tier-A module columns: renders capture only module-stable refs
// (StatusBadge, fmtDateTime) — no component closures.
const USER_COLUMNS: Column<TenantUserDTO>[] = [
  { key: "email", header: "Email", render: (u) => <span className="font-medium">{u.email}</span> },
  { key: "role", header: "Role", render: (u) => <StatusBadge value={u.role} /> },
  { key: "employeeName", header: "Employee", render: (u) => u.employeeName ?? "—" },
  { key: "status", header: "Status", render: (u) => <StatusBadge value={u.status} /> },
  { key: "lastLoginAt", header: "Last login", render: (u) => <span className="whitespace-nowrap text-muted-foreground">{fmtDateTime(u.lastLoginAt)}</span> },
];

function paymentRowKey(p: PaymentDTO) {
  return p.id;
}

function tenantUserRowKey(u: TenantUserDTO) {
  return u.id;
}

interface TenantDetailStats {
  employees: number;
  users: number;
  attendanceRecords: number;
  storageBytes: number;
  lastActivityAt: string | null;
}

export function TenantDetailTabs({
  tenant,
  stats,
  subscription,
  payments,
  tenantUsers,
  auditLogs,
  paymentColumns,
  paymentPreviewColumns,
  previewPayments,
}: {
  tenant: TenantDTO;
  stats: TenantDetailStats;
  subscription: SubscriptionDTO | null;
  payments: PaymentDTO[];
  tenantUsers: TenantUserDTO[];
  auditLogs: AuditLogDTO[];
  paymentColumns: Column<PaymentDTO>[];
  paymentPreviewColumns: Column<PaymentDTO>[];
  previewPayments: PaymentDTO[];
}) {
  return (
    <>
      <div className="flex flex-wrap items-center gap-3 rounded-lg border bg-card p-4 shadow-xs">
        <TenantLogoChip logoText={tenant.logoText} name={tenant.name} brandColor={tenant.brandColor} />
        <div className="min-w-0 flex-1">
          <p className="font-mono text-sm">{tenant.slug}.workzenhr.example</p>
          <p className="text-xs text-muted-foreground">
            {tenant.industry ?? "Industry not set"} · {tenant.companySize ?? "Size not set"} · Created {fmtDate(tenant.createdAt)}
            {tenant.suspendedAt ? ` · Suspended ${fmtDate(tenant.suspendedAt)}` : ""}
          </p>
        </div>
        <StatusBadge value={tenant.status} />
      </div>

      <Tabs defaultValue="overview">
        <TabsList>
          <TabsTrigger value="overview">Overview</TabsTrigger>
          <TabsTrigger value="payments">Payments</TabsTrigger>
          <TabsTrigger value="users">Users</TabsTrigger>
          <TabsTrigger value="activity">Activity</TabsTrigger>
        </TabsList>

        {/* ---------- Overview ---------- */}
        <TabsContent value="overview" className="mt-4 space-y-4">
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <StatCard label="Employees" value={stats.employees} hint="Active headcount" />
            <StatCard label="Users" value={stats.users} hint="Workspace logins" />
            <StatCard label="Attendance records" value={stats.attendanceRecords} hint="All time" />
            <StatCard label="Storage used" value={fmtBytes(stats.storageBytes)} hint="Documents & uploads" />
          </div>

          <div className="grid gap-4 lg:grid-cols-3">
            <Card className="shadow-xs">
              <CardHeader className="pb-3">
                <CardTitle className="text-sm font-medium">Subscription</CardTitle>
              </CardHeader>
              <CardContent className="space-y-3 text-sm">
                {subscription ? (
                  <>
                    <div className="flex items-center justify-between">
                      <span className="text-muted-foreground">Plan</span>
                      <span className="font-medium">{subscription.planName}</span>
                    </div>
                    <div className="flex items-center justify-between">
                      <span className="text-muted-foreground">Status</span>
                      <StatusBadge value={subscription.status} />
                    </div>
                    <div className="flex items-center justify-between">
                      <span className="text-muted-foreground">Billing cycle</span>
                      <span className="font-medium">{statusWord(subscription.billingCycle)}</span>
                    </div>
                    <div className="flex items-center justify-between">
                      <span className="text-muted-foreground">Seats</span>
                      <span className="font-medium tabular-nums">{subscription.seats}</span>
                    </div>
                    <div className="flex items-center justify-between">
                      <span className="text-muted-foreground">Period ends</span>
                      <span className="font-medium">{fmtDate(subscription.currentPeriodEnd)}</span>
                    </div>
                    <div className="flex items-center justify-between">
                      <span className="text-muted-foreground">Trial ends</span>
                      <span className="font-medium">{fmtDate(subscription.trialEndsAt)}</span>
                    </div>
                  </>
                ) : (
                  <p className="text-sm text-muted-foreground">No subscription on record for this workspace.</p>
                )}
              </CardContent>
            </Card>

            <div className="lg:col-span-2">
              <p className="mb-2 text-sm font-medium">Latest payments</p>
              <DataTable<PaymentDTO>
                columns={paymentPreviewColumns}
                rows={previewPayments}
                rowKey={paymentRowKey}
                compact
                emptyTitle="No payments yet"
                emptyDescription="Invoices appear here once the subscription is billed."
              />
            </div>
          </div>
        </TabsContent>

        {/* ---------- Payments ---------- */}
        <TabsContent value="payments" className="mt-4">
          <DataTable<PaymentDTO>
            columns={paymentColumns}
            rows={payments}
            rowKey={paymentRowKey}
            emptyTitle="No payments yet"
            emptyDescription="Invoices appear here once the subscription is billed."
          />
        </TabsContent>

        {/* ---------- Users ---------- */}
        <TabsContent value="users" className="mt-4">
          <DataTable<TenantUserDTO>
            columns={USER_COLUMNS}
            rows={tenantUsers}
            rowKey={tenantUserRowKey}
            emptyTitle="No workspace users"
            emptyDescription="Users are created from the tenant workspace or via sign-up."
          />
        </TabsContent>

        {/* ---------- Activity ---------- */}
        <TabsContent value="activity" className="mt-4">
          <Card className="shadow-xs">
            <CardHeader className="pb-3">
              <CardTitle className="flex items-center gap-2 text-sm font-medium">
                <History className="h-4 w-4 text-muted-foreground" /> Recent activity
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-3">
              {auditLogs.length === 0 ? (
                <p className="text-sm text-muted-foreground">No activity recorded for this workspace.</p>
              ) : (
                auditLogs.map((a) => (
                  <div key={a.id} className="border-b pb-3 last:border-0 last:pb-0">
                    <p className="text-sm leading-snug">{a.summary}</p>
                    <p className="mt-1 text-xs text-muted-foreground">
                      {a.actorEmail} · {a.action} · {timeAgo(a.createdAt)}
                    </p>
                  </div>
                ))
              )}
            </CardContent>
          </Card>
        </TabsContent>
      </Tabs>
    </>
  );
}
