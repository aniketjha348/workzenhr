"use client";

// Organization sidebar cards (workspace facts + enabled modules) — extracted
// from `OrganizationTab` in `SettingsPage.tsx`.
import { normalizeBaseDomain } from "@/config/base-domain";
import { Globe, ShieldCheck } from "lucide-react";
import { fmtDate } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";
import type { useTenantSession } from "@/modules/auth/services/session-store.client";
import { CopyButton } from "@/components/shared/CopyButton";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import type { OrganizationWithLock } from "./settings-types";

const BASE_DOMAIN = normalizeBaseDomain(process.env.NEXT_PUBLIC_BASE_DOMAIN);

function moduleLabel(key: string): string {
  return key
    .replace(/([a-z0-9])([A-Z])/g, "$1 $2")
    .replace(/[_-]+/g, " ")
    .replace(/\b\w/g, (letter) => letter.toUpperCase());
}

export function WorkspaceSidebar({
  org,
  session,
  features,
}: {
  org: OrganizationWithLock;
  session: ReturnType<typeof useTenantSession>;
  features: Record<string, boolean>;
}) {
  const workspaceUrl = `${org.slug}.${BASE_DOMAIN}`;
  const featureEntries = Object.entries(features);

  return (
    <div className="space-y-4">
      <Card className="shadow-xs">
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-sm font-semibold">
            <Globe className="h-4 w-4 text-primary-strong" aria-hidden="true" />
            Workspace
          </CardTitle>
        </CardHeader>
        <CardContent>
          <dl className="divide-y divide-border/60 text-sm">
            <div className="flex items-start justify-between gap-3 pb-3">
              <div className="min-w-0">
                <dt className="text-xs font-medium text-muted-foreground">Workspace URL</dt>
                <dd className="mt-0.5 break-all font-mono text-xs text-foreground">{workspaceUrl}</dd>
              </div>
              <CopyButton text={workspaceUrl} label="workspace URL" className="-mr-1 shrink-0" />
            </div>
            <div className="flex items-center justify-between gap-3 py-3">
              <dt className="text-xs font-medium text-muted-foreground">Status</dt>
              <dd>
                <StatusBadge value={org.status} />
              </dd>
            </div>
            {session && (
              <div className="flex items-center justify-between gap-3 py-3">
                <dt className="text-xs font-medium text-muted-foreground">Plan</dt>
                <dd className="text-right font-medium text-foreground">{session.tenant.planName}</dd>
              </div>
            )}
            <div className="flex items-center justify-between gap-3 pt-3">
              <dt className="text-xs font-medium text-muted-foreground">Created</dt>
              <dd className="text-right text-foreground">{fmtDate(org.createdAt)}</dd>
            </div>
          </dl>
        </CardContent>
      </Card>

      <Card className="shadow-xs">
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-sm font-semibold">
            <ShieldCheck className="h-4 w-4 text-primary-strong" aria-hidden="true" />
            Enabled modules
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-3">
          {featureEntries.length === 0 ? (
            <p className="text-xs text-muted-foreground">No modules are enabled for this workspace yet.</p>
          ) : (
            <ul aria-label="Workspace modules" className="flex flex-wrap gap-1.5">
              {featureEntries.map(([key, enabled]) => (
                <li key={key}>
                  <Badge
                    variant="outline"
                    title={`${moduleLabel(key)}: ${enabled ? "enabled" : "disabled"}`}
                    className={cn(
                      "text-xs font-medium",
                      enabled
                        ? "border-success/25 bg-success-subtle text-success dark:border-success/25 dark:bg-success-subtle dark:text-success"
                        : "border-border bg-neutral-subtle text-muted-foreground line-through dark:border-border dark:bg-neutral-subtle dark:text-muted-foreground",
                    )}
                  >
                    {moduleLabel(key)}
                  </Badge>
                </li>
              ))}
            </ul>
          )}
          <p className="text-xs leading-relaxed text-muted-foreground">
            Modules are controlled by your plan. Contact WorkZen support to change them.
          </p>
        </CardContent>
      </Card>
    </div>
  );
}
