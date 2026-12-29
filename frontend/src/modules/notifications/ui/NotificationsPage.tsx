"use client";

// WorkZen HR — Notifications inbox (ported from WorkZenHR web): full-page
// list with unread filtering + pagination, per-item mark-read, mark-all,
// and per-kind in-app preferences. Realtime pushes arrive over SSE and
// invalidate the ["notifications"] query prefix shared with the bell.
import { useCallback, useId, useMemo } from "react";
import { Bell, CheckCheck, MailOpen } from "lucide-react";
import {
  NOTIFICATIONS_PAGE_SIZE,
  useMarkAllNotificationsRead,
  useMarkNotificationRead,
  useNotificationsFeed,
} from "@/modules/notifications/services/notification-queries";
import { navigate } from "@/components/layout/router.client";
import { useUrlBool, useUrlString } from "@/shared/utils/use-url-state.client";
import { fmtDateTime } from "@/shared/utils/format";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { NotificationDTO } from "@/modules/notifications/types";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { PageHeader } from "@/components/shared/PageHeader";
import { SegmentedTabs } from "@/components/shared/SegmentedTabs";
import { WorkflowExecutionsSection, WorkflowRulesSection } from "./WorkflowAdminSection";
import { WebhooksSection } from "./WebhooksSection";
import { KIND_LABELS, NotificationPreferencesCard } from "./NotificationPreferencesCard";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Label } from "@/components/ui/label";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import { cn } from "@/shared/utils/cn";

const PAGE_SIZE = NOTIFICATIONS_PAGE_SIZE;

export default function NotificationsPage() {
  const tabsId = useId();
  // URL-backed (Phase 1 Batch 0 proof): ?unreadOnly=1 deep-links straight
  // to the filtered inbox; toggling pushes history so Back untoggles.
  const [unreadOnly, setUnreadOnly] = useUrlBool("unreadOnly", false);

  // Workflow automations (V23) sit beside the inbox; every workflow
  // endpoint requires settings:manage, so the tabs only exist with it.
  const permissions = usePermissions();
  const canManageWorkflows = hasPerm(permissions, "settings:manage");
  // Outbound integrations live beside the inbox too; the webhook API (reads
  // included) is gated on notifications:manage_webhooks, so the tab only
  // exists with it.
  const canManageWebhooks = hasPerm(permissions, "notifications:manage_webhooks");
  const tabs = useMemo(() => {
    const t = [{ key: "inbox", label: "Inbox" }];
    if (canManageWorkflows) {
      t.push({ key: "workflows", label: "Workflows" });
      t.push({ key: "executions", label: "Executions" });
    }
    if (canManageWebhooks) t.push({ key: "webhooks", label: "Webhooks" });
    return t;
  }, [canManageWorkflows, canManageWebhooks]);
  const [tabParam, setTabParam] = useUrlString("tab", "inbox");
  const effectiveTab = tabs.some((t) => t.key === tabParam) ? tabParam : "inbox";

  const feed = useNotificationsFeed(unreadOnly, { pageSize: PAGE_SIZE });
  const refetchFeed = feed.refetch;
  const handleRetry = useCallback(() => {
    void refetchFeed();
  }, [refetchFeed]);

  const rows = feed.data?.pages.flatMap((p) => p.rows) ?? [];
  const unread = feed.data?.pages[0]?.unread ?? 0;

  const markRead = useMarkNotificationRead();
  const markAllRead = useMarkAllNotificationsRead();

  function openNotification(n: NotificationDTO) {
    if (!n.readAt) markRead.mutate(n.id);
    if (n.link) {
      const target = n.link.startsWith("#") ? n.link.slice(1) : n.link;
      if (target.startsWith("/") && !target.startsWith("//") && !target.startsWith("/\\")) {
        navigate(target);
      }
    }
  }

  return (
    <>
      <PageHeader icon={Bell} animate
        title="Notifications"
        description="Everything that needs your attention, in one inbox."
        actions={
          effectiveTab === "inbox" ? (
            <Button
              variant="outline"
              size="sm"
              onClick={() => markAllRead.mutate()}
              disabled={unread === 0 || markAllRead.isPending}
            >
              <CheckCheck className="mr-1.5 h-4 w-4" aria-hidden="true" />
              Mark all as read{unread > 0 ? ` (${unread})` : ""}
            </Button>
          ) : undefined
        }
      />

      {tabs.length > 1 && (
        <SegmentedTabs
          tabs={tabs}
          active={effectiveTab}
          onChange={(k) => setTabParam(k)}
          idPrefix={tabsId}
          panelMode="active"
          aria-label="Notification administration sections"
        />
      )}

      <div
        className={tabs.length > 1 ? "mt-4" : undefined}
        id={tabs.length > 1 ? `${tabsId}-panel-${effectiveTab}` : undefined}
        role={tabs.length > 1 ? "tabpanel" : undefined}
        aria-labelledby={tabs.length > 1 ? `${tabsId}-tab-${effectiveTab}` : undefined}
        tabIndex={tabs.length > 1 ? 0 : undefined}
      >
      {effectiveTab === "workflows" && <WorkflowRulesSection canManage={canManageWorkflows} />}
      {effectiveTab === "executions" && <WorkflowExecutionsSection canManage={canManageWorkflows} />}
      {effectiveTab === "webhooks" && <WebhooksSection canManage={canManageWebhooks} />}

      {effectiveTab === "inbox" && (
        <>
      <div className="flex items-center gap-2">
        <Switch id="unread-only" checked={unreadOnly} onCheckedChange={setUnreadOnly} />
        <Label htmlFor="unread-only">Unread only</Label>
      </div>

      {feed.isError ? (
        <InlineErrorMessage
          message={(feed.error as Error).message || "Could not load notifications."}
          error={feed.error} onRetry={handleRetry}
        />
      ) : feed.isPending ? (
        <div className="space-y-2" role="status" aria-label="Loading notifications">
          {[0, 1, 2, 3].map((i) => (
            <Skeleton key={i} className="h-16 w-full" />
          ))}
        </div>
      ) : rows.length === 0 ? (
        <EmptyState
          icon={Bell}
          title={unreadOnly ? "No unread notifications" : "No notifications yet"}
          description={unreadOnly ? "You're all caught up." : "Leave, payroll and system alerts will appear here."}
        />
      ) : (
        <div className="space-y-2">
          {rows.map((n) => (
            <Card
              key={n.id}
              className={cn(
                "overflow-hidden transition-colors",
                !n.readAt && "border-primary/40 bg-primary/5"
              )}
            >
              <button
                type="button"
                onClick={() => openNotification(n)}
                className="flex w-full items-start gap-3 p-4 text-left outline-none transition-colors hover:bg-accent/50 focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring"
              >
                <MailOpen className={cn("mt-0.5 h-4 w-4 shrink-0", n.readAt ? "text-muted-foreground" : "text-primary-strong")} aria-hidden="true" />
                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <p className={cn("text-sm", n.readAt ? "font-medium" : "font-semibold")}>{n.title}</p>
                    <Badge variant="secondary">{KIND_LABELS[n.kind] ?? n.kind}</Badge>
                  </div>
                  {n.body && <p className="mt-0.5 text-sm text-muted-foreground">{n.body}</p>}
                  <p className="mt-1 text-xs text-muted-foreground">{fmtDateTime(n.createdAt)}</p>
                </div>
                {!n.readAt && <span className="mt-1.5 h-2 w-2 shrink-0 rounded-full bg-primary" aria-label="Unread" />}
              </button>
            </Card>
          ))}
          {feed.hasNextPage && (
            <div className="flex justify-center pt-2">
              <Button variant="outline" onClick={() => void feed.fetchNextPage()} disabled={feed.isFetchingNextPage}>
                {feed.isFetchingNextPage ? "Loading…" : "Load more"}
              </Button>
            </div>
          )}
        </div>
      )}

      <NotificationPreferencesCard />
        </>
      )}
      </div>
    </>
  );
}

