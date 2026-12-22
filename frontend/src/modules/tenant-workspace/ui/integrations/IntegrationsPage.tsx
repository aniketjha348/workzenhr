"use client";

// WorkZen HR - Integrations directory (issue #42).
//
// Truthful availability, not a marketing grid: each connection is either
// available now (with a real action into the shipped setup surface),
// coming soon (no action at all), or managed by the platform. Health and
// last-sync data come from the same endpoints the setup surfaces use - no
// parallel source of truth.

import type { ReactNode } from "react";
import { useQuery } from "@tanstack/react-query";
import {
  Calendar,
  CreditCard,
  Fingerprint,
  KanbanSquare,
  Mail,
  MessageCircle,
  MessageSquare,
  Plug,
  Terminal,
  Video,
  Webhook,
  type LucideIcon,
} from "lucide-react";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { PageHeader } from "@/components/shared/PageHeader";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { Link } from "@/components/layout/router.client";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { BIOMETRIC_BASE, type DashboardDto } from "@/modules/attendance/ui/biometric-types";

const WEBHOOKS_TAB = "/app/notifications?tab=webhooks";
const BIOMETRIC_TAB = "/app/attendance?tab=biometric";

function relativeTime(iso: string | null): string {
  if (!iso) return "never";
  const then = new Date(iso).getTime();
  if (Number.isNaN(then)) return "never";
  const minutes = Math.max(0, Math.round((Date.now() - then) / 60000));
  if (minutes < 1) return "just now";
  if (minutes < 60) return `${minutes}m ago`;
  const hours = Math.round(minutes / 60);
  if (hours < 24) return `${hours}h ago`;
  return `${Math.round(hours / 24)}d ago`;
}

function IntegrationCard({
  icon: Icon,
  name,
  description,
  status,
  children,
}: {
  icon: LucideIcon;
  name: string;
  description: string;
  status: ReactNode;
  children?: ReactNode;
}) {
  return (
    <Card className="p-0">
      <CardContent className="flex h-full flex-col gap-3 p-5">
        <div className="flex items-start justify-between gap-3">
          <div className="flex min-w-0 items-center gap-3">
            <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg border bg-muted/40 text-muted-foreground">
              <Icon className="h-5 w-5" aria-hidden="true" />
            </span>
            <p className="min-w-0 text-sm font-semibold">{name}</p>
          </div>
          {status}
        </div>
        <p className="text-sm text-muted-foreground">{description}</p>
        {children}
      </CardContent>
    </Card>
  );
}

function SectionHeading({ title, description }: { title: string; description: string }) {
  return (
    <div className="space-y-1">
      <h2 className="text-sm font-semibold">{title}</h2>
      <p className="text-sm text-muted-foreground">{description}</p>
    </div>
  );
}

function BiometricCard({ canManage }: { canManage: boolean }) {
  const session = useTenantSession();
  // Mirror AttendancePage's module gate so the card never links into the
  // attendance RestrictedState when the plan/feature is off.
  const attendanceEnabled =
    !session || (session.tenant.features.attendance !== false && session.planModules.includes("attendance"));
  const dashboard = useQuery({
    queryKey: ["attendance", "biometric", "dashboard"],
    queryFn: () => api.get<DashboardDto>(`${BIOMETRIC_BASE}/dashboard`),
    enabled: canManage && attendanceEnabled,
  });

  return (
    <IntegrationCard
      icon={Fingerprint}
      name="Biometric attendance devices"
      description="Pull punches from on-premise biometric devices through the connector, map device codes to employees and watch sync health."
      status={<Badge variant="success">Available</Badge>}
    >
      {!attendanceEnabled ? (
        <p className="text-xs text-muted-foreground">
          Attendance is disabled for this workspace - enable it under billing to connect devices.
        </p>
      ) : !canManage ? (
        <p className="text-xs text-muted-foreground">
          Needs the device-management permission - ask your workspace admin.
        </p>
      ) : dashboard.isPending ? (
        <div className="space-y-2" role="status" aria-label="Loading device status">
          <Skeleton className="h-4 w-56" />
        </div>
      ) : dashboard.isError ? (
        <InlineErrorMessage
          message={dashboard.error.message}
          error={dashboard.error}
          onRetry={() => void dashboard.refetch()}
        />
      ) : (
        <div className="space-y-2">
          <p className="text-xs text-muted-foreground">
            {dashboard.data.connectedDevices}/{dashboard.data.totalDevices} devices connected ·{" "}
            {dashboard.data.totalConnectors} connector(s) · last sync {relativeTime(dashboard.data.lastSyncAt)}
          </p>
          {dashboard.data.failedEvents > 0 && (
            <p className="text-xs text-warning-foreground dark:text-warning">
              {dashboard.data.failedEvents} failed punch event(s) need attention.
            </p>
          )}
          <Link
            to={BIOMETRIC_TAB}
            className="inline-flex rounded-sm text-sm font-medium text-primary-strong hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          >
            Manage devices
          </Link>
        </div>
      )}
    </IntegrationCard>
  );
}

export default function IntegrationsPage() {
  const permissions = usePermissions();
  const canManageDevices = hasPerm(permissions, "attendance:manage_devices");
  const canManageWebhooks = hasPerm(permissions, "notifications:manage_webhooks");

  return (
    <>
      <PageHeader
        icon={Plug}
        title="Integrations"
        description="What connects to your workspace today, what is coming, and what the platform manages for you."
      />

      <div className="space-y-4">
        <section className="space-y-3">
          <SectionHeading
            title="Available now"
            description="Shipped connections with a real setup surface."
          />
          <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
            <BiometricCard canManage={canManageDevices} />
            <IntegrationCard
              icon={Webhook}
              name="Webhooks"
              description="Send workspace events to your own endpoints, with delivery history and retries."
              status={<Badge variant="success">Available</Badge>}
            >
              {canManageWebhooks ? (
                <Link
                  to={WEBHOOKS_TAB}
                  className="inline-flex rounded-sm text-sm font-medium text-primary-strong hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                >
                  Configure webhooks
                </Link>
              ) : (
                <p className="text-xs text-muted-foreground">
                  Needs the webhook-management permission - ask your workspace admin.
                </p>
              )}
            </IntegrationCard>
            <IntegrationCard
              icon={Terminal}
              name="REST API"
              description="Server-to-server access to your workspace data with scoped credentials."
              status={<Badge variant="success">Available</Badge>}
            >
              <p className="text-xs text-muted-foreground">
                Self-serve API keys are not available yet - request API access from your
                WorkZen HR administrator.
              </p>
            </IntegrationCard>
          </div>
        </section>

        <section className="space-y-3">
          <SectionHeading
            title="Coming soon"
            description="On the roadmap - nothing to connect yet, so no buttons pretend otherwise."
          />
          <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
            {[
              { icon: Calendar, name: "Google Workspace", note: "Calendar sync" },
              { icon: MessageSquare, name: "Slack", note: "Notifications" },
              { icon: KanbanSquare, name: "Jira", note: "Time tracking" },
              { icon: Video, name: "Zoom", note: "Interview calls" },
              { icon: MessageCircle, name: "WhatsApp alerts", note: "Announcements" },
            ].map(({ icon, name, note }) => (
              <IntegrationCard
                key={name}
                icon={icon}
                name={name}
                description={note}
                status={<Badge variant="neutral">Coming soon</Badge>}
              />
            ))}
          </div>
        </section>

        <section className="space-y-3">
          <SectionHeading
            title="Managed for you"
            description="Platform-level services - nothing to connect inside a workspace."
          />
          <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
            <IntegrationCard
              icon={Mail}
              name="Email delivery"
              description="Transactional email (invites, verification, password resets) is sent by the platform's configured mail service."
              status={<Badge variant="info">Platform-managed</Badge>}
            />
            <IntegrationCard
              icon={CreditCard}
              name="Razorpay payments"
              description="Used by WorkZen HR billing for subscription payments - your workspace has nothing to connect."
              status={<Badge variant="info">Platform-managed</Badge>}
            />
          </div>
        </section>
      </div>
    </>
  );
}
