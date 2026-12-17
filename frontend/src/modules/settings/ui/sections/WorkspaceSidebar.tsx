"use client";

// Organization sidebar cards (workspace facts + enabled modules) — extracted
// verbatim from `OrganizationTab` in `SettingsPage.tsx`.
import { normalizeBaseDomain } from "@/config/base-domain";
import { Globe, ShieldCheck } from "lucide-react";
import { fmtDate } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";
import type { useTenantSession } from "@/modules/auth/services/session-store.client";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent } from "@/components/ui/card";
import type { OrganizationWithLock } from "./settings-types";

const BASE_DOMAIN = normalizeBaseDomain(process.env.NEXT_PUBLIC_BASE_DOMAIN);

export function WorkspaceSidebar({
  org,
  session,
  features,
}: {
  org: OrganizationWithLock;
  session: ReturnType<typeof useTenantSession>;
  features: Record<string, boolean>;
}) {
  return (
    <div className="space-y-4">
      <Card className="shadow-xs">
        <CardContent className="space-y-3.5 p-5">
          <div className="flex items-center gap-2">
            <Globe className="h-4 w-4 text-primary" />
            <p className="text-sm font-semibold">Workspace</p>
          </div>
          <div className="space-y-3 text-sm">
            <div>
              <p className="text-xs font-medium text-muted-foreground">Workspace URL</p>
              <p className="mt-0.5 break-all font-mono text-xs">{org.slug}.{BASE_DOMAIN}</p>
            </div>
            <div>
              <p className="text-xs font-medium text-muted-foreground">Created</p>
              <p className="mt-0.5">{fmtDate(org.createdAt)}</p>
            </div>
            <div>
              <p className="text-xs font-medium text-muted-foreground">Status</p>
              <div className="mt-1"><StatusBadge value={org.status} /></div>
            </div>
            {session && (
              <div>
                <p className="text-xs font-medium text-muted-foreground">Plan</p>
                <p className="mt-0.5">{session.tenant.planName}</p>
              </div>
            )}
          </div>
        </CardContent>
      </Card>

      <Card className="shadow-xs">
        <CardContent className="space-y-3 p-5">
          <div className="flex items-center gap-2">
            <ShieldCheck className="h-4 w-4 text-primary" />
            <p className="text-sm font-semibold">Enabled modules</p>
          </div>
          <div className="flex flex-wrap gap-1.5">
            {Object.entries(features).map(([key, enabled]) => (
              <Badge
                key={key}
                variant="outline"
                className={cn(
                  "text-xs",
                  enabled
                    ? "border-success/25 bg-success-subtle text-success dark:border-success/25 dark:bg-success-subtle dark:text-success"
                    : "border-border bg-neutral-subtle text-muted-foreground line-through dark:border-border dark:bg-neutral-subtle dark:text-muted-foreground"
                )}
              >
                {key}
              </Badge>
            ))}
          </div>
          <p className="text-xs text-muted-foreground">
            Modules are controlled by your plan. Contact WorkZen support to change them.
          </p>
        </CardContent>
      </Card>
    </div>
  );
}
