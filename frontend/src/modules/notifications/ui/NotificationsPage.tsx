"use client";

// WorkZen HR — Notifications inbox (ported from WorkZenHR web): full-page
// list with unread filtering + pagination, per-item mark-read, mark-all,
// and per-kind in-app preferences. Realtime pushes arrive over SSE and
// invalidate the ["notifications"] query prefix shared with the bell.
import { useCallback, useMemo } from "react";
import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Bell, CheckCheck, MailOpen } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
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
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Label } from "@/components/ui/label";
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import { cn } from "@/shared/utils/cn";

const PAGE_SIZE = 20;

const KIND_LABELS: Record<string, string> = {
  INFO: "General",
  LEAVE: "Leave",
  PAYROLL: "Payroll",
  RECRUITMENT: "Recruitment",
  PERFORMANCE: "Performance",
  SYSTEM: "System",
  ANNOUNCEMENT: "Announcements",
  ATTENDANCE: "Attendance",
  DOCUMENT: "Documents",
};

interface PagedNotifications {
  rows: NotificationDTO[];
  unread: number;
  total: number;
  page: number;
  pageSize: number;
}

export default function NotificationsPage() {
  const qc = useQueryClient();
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

  const feed = useInfiniteQuery<PagedNotifications>({
    queryKey: ["notifications", "inbox", unreadOnly],
    queryFn: ({ pageParam }) =>
      api.get<PagedNotifications>(
        `/api/v1/tenant/notifications?page=${pageParam}&pageSize=${PAGE_SIZE}${unreadOnly ? "&unreadOnly=true" : ""}`
      ),
    initialPageParam: 1,
    getNextPageParam: (last) => (last.page * last.pageSize < last.total ? last.page + 1 : undefined),
  });
  const refetchFeed = feed.refetch;
  const handleRetry = useCallback(() => {
    void refetchFeed();
  }, [refetchFeed]);

  const rows = feed.data?.pages.flatMap((p) => p.rows) ?? [];
  const unread = feed.data?.pages[0]?.unread ?? 0;

  const markRead = useMutation({
    mutationFn: (id: string) => api.post(`/api/v1/tenant/notifications/${id}/read`),
    onSuccess: () => void qc.invalidateQueries({ queryKey: ["notifications"] }),
    onError: (err: Error) => toast.error(err.message),
  });
  const markAllRead = useMutation({
    mutationFn: () => api.post("/api/v1/tenant/notifications/read-all"),
    onSuccess: () => {
      toast.success("All notifications marked as read");
      void qc.invalidateQueries({ queryKey: ["notifications"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  function openNotification(n: NotificationDTO) {
    if (!n.readAt) markRead.mutate(n.id);
    if (n.link) {
      const target = n.link.replace(/^#/, "");
      if (target.startsWith("/")) navigate(target);
    }
  }

  return (
    <>
      <PageHeader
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
        <SegmentedTabs tabs={tabs} active={effectiveTab} onChange={(k) => setTabParam(k)} />
      )}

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
                "cursor-pointer transition-colors hover:bg-accent/50",
                !n.readAt && "border-primary/40 bg-primary/5"
              )}
              onClick={() => openNotification(n)}
            >
              <CardContent className="flex items-start gap-3 p-4">
                <MailOpen className={cn("mt-0.5 h-4 w-4 shrink-0", n.readAt ? "text-muted-foreground" : "text-primary")} />
                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <p className={cn("text-sm", n.readAt ? "font-medium" : "font-semibold")}>{n.title}</p>
                    <Badge variant="secondary">{KIND_LABELS[n.kind] ?? n.kind}</Badge>
                  </div>
                  {n.body && <p className="mt-0.5 text-sm text-muted-foreground">{n.body}</p>}
                  <p className="mt-1 text-xs text-muted-foreground">{fmtDateTime(n.createdAt)}</p>
                </div>
                {!n.readAt && <span className="mt-1.5 h-2 w-2 shrink-0 rounded-full bg-primary" aria-label="Unread" />}
              </CardContent>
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

      <PreferencesCard />
        </>
      )}
    </>
  );
}

function PreferencesCard() {
  const qc = useQueryClient();
  const prefsQ = useQuery({
    queryKey: ["notifications", "preferences"],
    queryFn: () =>
      api.get<{ prefs: Record<string, boolean>; kinds: string[] }>("/api/v1/tenant/notifications/preferences"),
  });

  const save = useMutation({
    mutationFn: (prefs: Record<string, boolean>) =>
      api.put("/api/v1/tenant/notifications/preferences", { prefs }),
    onSuccess: () => void qc.invalidateQueries({ queryKey: ["notifications", "preferences"] }),
    onError: (err: Error) => toast.error(err.message),
  });

  if (prefsQ.isPending) return null;
  if (prefsQ.isError) return null;
  const { prefs, kinds } = prefsQ.data;

  return (
    <Card>
      <CardContent className="space-y-4 p-5">
        <div>
          <h2 className="text-sm font-semibold">Notification preferences</h2>
          <p className="text-sm text-muted-foreground">
            Choose which kinds of in-app notifications you want to receive. Email delivery is not yet configured.
          </p>
        </div>
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {kinds.map((kind) => (
            <div key={kind} className="flex items-center justify-between gap-3 rounded-md border p-3">
              <Label htmlFor={`pref-${kind}`}>{KIND_LABELS[kind] ?? kind}</Label>
              <Switch
                id={`pref-${kind}`}
                checked={prefs[kind] !== false}
                disabled={save.isPending}
                onCheckedChange={(checked) => save.mutate({ ...prefs, [kind]: checked })}
              />
            </div>
          ))}
        </div>
      </CardContent>
    </Card>
  );
}
