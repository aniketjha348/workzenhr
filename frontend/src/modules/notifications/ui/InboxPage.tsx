"use client";

// WorkZen HR — unified Inbox (#63).
//
// One destination for "Needs action" (approvals assigned to the signed-in
// user) and "Updates" (the notification feed). It composes the existing
// approvals inbox and notifications APIs — no duplicated records and no
// second approval source of truth: approvals are decided by the shared
// InboxList (leave PATCH / leave/requests/{id}, other modules deep-link to
// their own review screens) and notifications use the same mark-read /
// mark-all endpoints as the bell and notifications page. Workflow-builder
// configuration stays on the Approvals page behind approvals:manage.

import { useCallback, useId, useMemo, useSyncExternalStore } from "react";
import { Bell, CheckCheck, Inbox, ListChecks, MailOpen, TimerReset, UserCheck } from "lucide-react";
import { Link, navigate } from "@/components/layout/router.client";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState } from "@/components/shared/EmptyState";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { PageHeader } from "@/components/shared/PageHeader";
import { SegmentedTabPanel, SegmentedTabs } from "@/components/shared/SegmentedTabs";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { fmtDate, fmtDateTime, timeAgo } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";
import {
  getConnectivityState,
  getServerConnectivitySnapshot,
  subscribeConnectivity,
} from "@/shared/utils/connectivity";
import { canApproveAny, useApprovalsInbox } from "@/modules/approvals/services/approval-queries";
import { tatFor } from "@/modules/approvals/services/approval-tat";
import { MODULE_LABELS, type ApprovalModule } from "@/modules/approvals/services/approval-chain";
import { InboxList } from "@/modules/approvals/ui/ApprovalsInbox";
import {
  useMarkAllNotificationsRead,
  useMarkNotificationRead,
  useNotificationsFeed,
} from "@/modules/notifications/services/notification-queries";
import type { NotificationDTO } from "@/modules/notifications/types";

type InboxTab = "needs-action" | "updates";

function UpdatesList({
  rows,
  loading,
  error,
  onRetry,
  hasMore,
  loadingMore,
  onLoadMore,
}: {
  rows: NotificationDTO[];
  loading: boolean;
  error: unknown;
  onRetry: () => void;
  hasMore: boolean;
  loadingMore: boolean;
  onLoadMore: () => void;
}) {
  const markRead = useMarkNotificationRead();

  function open(n: NotificationDTO) {
    if (!n.readAt) markRead.mutate(n.id);
    if (n.link) {
      const target = n.link.startsWith("#") ? n.link.slice(1) : n.link;
      if (target.startsWith("/") && !target.startsWith("//") && !target.startsWith("/\\")) {
        navigate(target);
      }
    }
  }

  if (loading) {
    return (
      <div className="space-y-2" aria-hidden="true">
        <Skeleton className="h-16 w-full" />
        <Skeleton className="h-16 w-full" />
        <Skeleton className="h-16 w-full" />
      </div>
    );
  }
  if (error) {
    return (
      <InlineErrorMessage
        message={error instanceof Error ? error.message : "Could not load updates."}
        error={error}
        onRetry={onRetry}
      />
    );
  }
  if (rows.length === 0) {
    return <EmptyState icon={MailOpen} title="No updates yet" description="Leave decisions, payroll, attendance and system updates appear here." />;
  }

  return (
    <div className="space-y-2">
      <ul className="divide-y rounded-lg border bg-card">
        {rows.map((n) => {
          const unread = !n.readAt;
          return (
            <li key={n.id}>
              <button
                type="button"
                onClick={() => open(n)}
                className="flex w-full items-start gap-3 px-3 py-3 text-left outline-none transition-colors hover:bg-accent/60 focus-visible:ring-2 focus-visible:ring-ring max-sm:min-h-14"
              >
                <span
                  className={cn(
                    "mt-1.5 h-2 w-2 shrink-0 rounded-full",
                    unread ? "bg-primary" : "bg-transparent"
                  )}
                  aria-hidden="true"
                />
                <span className="min-w-0 flex-1">
                  <span className="flex flex-wrap items-center gap-2">
                    <span className={cn("text-sm", unread ? "font-semibold" : "font-medium")}>{n.title}</span>
                    {unread && <Badge variant="secondary" className="text-2xs">Unread</Badge>}
                  </span>
                  {n.body && <span className="mt-0.5 block text-xs text-muted-foreground">{n.body}</span>}
                  <span className="mt-1 block text-2xs text-muted-foreground" title={fmtDateTime(n.createdAt)}>
                    {timeAgo(n.createdAt)}
                  </span>
                </span>
              </button>
            </li>
          );
        })}
      </ul>
      {hasMore && (
        <Button variant="outline" size="sm" className="w-full" loading={loadingMore} onClick={onLoadMore}>
          Load more updates
        </Button>
      )}
    </div>
  );
}

export default function InboxPage() {
  const tabsId = useId();
  const permissions = usePermissions();
  const canApprove = useMemo(() => canApproveAny(permissions), [permissions]);
  const canSeeApprovals = hasPerm(permissions, "approvals:manage") || canApprove;
  // Everyone can read notifications; workflow config stays on /app/approvals.
  const connectivity = useSyncExternalStore(
    subscribeConnectivity,
    getConnectivityState,
    getServerConnectivitySnapshot
  );
  const offline = connectivity === "offline";

  const tabs: { key: InboxTab; label: string }[] = canSeeApprovals
    ? [
        { key: "needs-action", label: "Needs action" },
        { key: "updates", label: "Updates" },
      ]
    : [{ key: "updates", label: "Updates" }];
  const [tabParam, setTabParam] = useUrlString("tab", canSeeApprovals ? "needs-action" : "updates");
  const tab: InboxTab = tabs.some((t) => t.key === tabParam) ? (tabParam as InboxTab) : tabs[0].key;

  const inboxQ = useApprovalsInbox({ enabled: canSeeApprovals });
  const inboxRows = useMemo(() => inboxQ.data?.rows ?? [], [inboxQ.data]);
  const incomingDelegations = inboxQ.data?.incomingDelegations ?? [];
  const outgoingDelegations = inboxQ.data?.outgoingDelegations ?? [];
  const [moduleParam, setModuleParam] = useUrlString("module", "ALL");
  const moduleOptions = useMemo(() => {
    const seen = new Set<string>();
    const options: { value: string; label: string }[] = [];
    for (const row of inboxRows) {
      if (!row.module || seen.has(row.module)) continue;
      seen.add(row.module);
      options.push({
        value: row.module,
        label: MODULE_LABELS[row.module as ApprovalModule] ?? row.module,
      });
    }
    return options;
  }, [inboxRows]);
  const visibleRows =
    moduleParam === "ALL" ? inboxRows : inboxRows.filter((row) => row.module === moduleParam);
  const overdue = inboxRows.filter((row) => tatFor(row.createdAt)?.state === "OVERDUE").length;
  const feedQ = useNotificationsFeed(false, { enabled: !offline });
  const notifications = feedQ.data?.pages.flatMap((p) => p.rows) ?? [];
  const unread = feedQ.data?.pages[0]?.unread ?? 0;
  const markAllRead = useMarkAllNotificationsRead();

  const refetchInbox = inboxQ.refetch;
  const handleInboxRetry = useCallback(() => void refetchInbox(), [refetchInbox]);
  const refetchFeed = feedQ.refetch;
  const handleFeedRetry = useCallback(() => void refetchFeed(), [refetchFeed]);
  const fetchMore = feedQ.fetchNextPage;
  const handleLoadMore = useCallback(() => void fetchMore(), [fetchMore]);

  return (
    <>
      <PageHeader icon={Inbox} animate
        title="Inbox"
        description="Updates and anything waiting on your decision."
        actions={
          tab === "updates" && unread > 0 ? (
            <Button
              variant="outline"
              size="sm"
              onClick={() => markAllRead.mutate()}
              disabled={markAllRead.isPending}
            >
              <CheckCheck className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Mark all read
            </Button>
          ) : undefined
        }
      />

      <div className="mb-4 flex flex-wrap items-center gap-2" aria-label="Inbox summary">
        {canSeeApprovals && (
          <Badge variant={inboxRows.length > 0 ? "default" : "outline"} className="tabular-nums">
            <ListChecks className="mr-1 h-3.5 w-3.5" aria-hidden="true" />
            {inboxQ.isLoading ? "…" : inboxRows.length} needs action
          </Badge>
        )}
        <Badge variant={unread > 0 ? "default" : "outline"} className="tabular-nums">
          <Bell className="mr-1 h-3.5 w-3.5" aria-hidden="true" />
          {feedQ.isLoading ? "…" : unread} unread
        </Badge>
        {canSeeApprovals && overdue > 0 && (
          <Badge variant="outline" className="tabular-nums border-danger/30 bg-danger-subtle text-danger">
            <TimerReset className="mr-1 h-3.5 w-3.5" aria-hidden="true" />
            {overdue} overdue
          </Badge>
        )}
      </div>

      {(incomingDelegations.length > 0 || outgoingDelegations.length > 0) && (
        <div className="mb-4 space-y-2">
          {incomingDelegations.map((delegation) => (
            <p
              key={delegation.id}
              role="status"
              className="flex flex-wrap items-center gap-1.5 rounded-lg border border-primary/30 bg-primary/5 px-3 py-2 text-xs"
            >
              <UserCheck className="h-3.5 w-3.5 text-primary-strong" aria-hidden="true" />
              <span className="font-medium">{delegation.fromEmail ?? "A colleague"}</span> handed you
              their approvals until {fmtDate(delegation.endsAt)} · {delegation.moduleLabel}
            </p>
          ))}
          {outgoingDelegations.map((delegation) => (
            <p
              key={delegation.id}
              role="status"
              className="flex flex-wrap items-center gap-1.5 rounded-lg border border-warning/30 bg-warning-subtle px-3 py-2 text-xs"
            >
              <UserCheck className="h-3.5 w-3.5 text-warning" aria-hidden="true" />
              You handed approvals to <span className="font-medium">{delegation.toEmail ?? "a colleague"}</span>{" "}
              until {fmtDate(delegation.endsAt)} · {delegation.moduleLabel}
            </p>
          ))}
        </div>
      )}

      {canSeeApprovals && tab === "needs-action" && inboxRows.length > 0 && (
        <div className="mb-4 flex flex-wrap items-end gap-2">
          <FilterSelect
            label="Module"
            value={moduleParam}
            onChange={setModuleParam}
            options={moduleOptions}
            placeholder="All requests"
            className="w-52"
          />
          {moduleParam !== "ALL" && (
            <Button variant="ghost" size="sm" onClick={() => setModuleParam("ALL")}>
              Clear filter
            </Button>
          )}
        </div>
      )}

      {offline && (
        <p
          role="status"
          className="mb-4 rounded-lg border border-warning/30 bg-warning-subtle px-3 py-2 text-xs font-medium text-warning-foreground dark:text-warning"
        >
          You&apos;re offline — updates may be out of date. Actions like approve or mark-read need a
          connection and will report an error instead of pretending to succeed.
        </p>
      )}

      <SegmentedTabs
        tabs={tabs}
        active={tab}
        onChange={(key) => setTabParam(key)}
        idPrefix={tabsId}
        panelMode="active"
        aria-label="Inbox sections"
      />

      <SegmentedTabPanel idPrefix={tabsId} tabKey={tab} activeKey={tab} className="mt-4">
        {tab === "needs-action" && canSeeApprovals && (
          <>
            {inboxQ.isLoading ? (
              <div className="space-y-2" aria-hidden="true">
                <Skeleton className="h-16 w-full" />
                <Skeleton className="h-16 w-full" />
              </div>
            ) : inboxQ.isError ? (
              <InlineErrorMessage
                message={inboxQ.error instanceof Error ? inboxQ.error.message : "Could not load approvals."}
                error={inboxQ.error}
                onRetry={handleInboxRetry}
              />
            ) : (
              <>
                {moduleParam !== "ALL" && visibleRows.length === 0 ? (
                  <EmptyState
                    title="Nothing waiting in this module"
                    description="Clear the module filter to see the rest of your queue."
                  />
                ) : (
                  <InboxList rows={visibleRows} />
                )}
                <p className="mt-3 text-xs text-muted-foreground">
                  Approval workflow configuration lives in{" "}
                  <Link to="/app/approvals" className="font-medium text-primary-strong hover:underline">
                    Approvals
                  </Link>
                  .
                </p>
              </>
            )}
          </>
        )}
        {tab === "updates" && (
          <>
            <UpdatesList
              rows={notifications}
              loading={feedQ.isLoading}
              error={feedQ.isError ? feedQ.error : null}
              onRetry={handleFeedRetry}
              hasMore={Boolean(feedQ.hasNextPage)}
              loadingMore={feedQ.isFetchingNextPage}
              onLoadMore={handleLoadMore}
            />
            <p className="mt-3 text-xs text-muted-foreground">
              <Link to="/app/notifications" className="font-medium text-primary-strong hover:underline">
                Open notification settings and full history
              </Link>
            </p>
          </>
        )}
      </SegmentedTabPanel>
    </>
  );
}
