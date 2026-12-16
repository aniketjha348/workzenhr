"use client";

// ActivityFeedWidget (Task C3, ruling P11): a props-fed activity list.
// Live updates are an OPT-IN prop, not a default subscription: when
// `live` is true a tiny bridge component mounts the B2
// `useNotificationStream` hook (the EXISTING backend SSE stream — no
// new routes, P11) and prepends deduped pushes to the props-fed items.
// The bridge is a separate component so the hook is called
// unconditionally inside it while the widget mount stays conditional
// on `live`; with live=false the EventSource factory is never
// consulted. `liveEventSourceFactory` exists for tests/hosts.
//
// Kind filtering (C1 ActivityFeedWidgetConfig.filterTypes) renders
// All + per-kind chips when `filterTypes` is supplied.

import { useCallback, useState, type ReactNode } from "react";
import type { LucideIcon } from "lucide-react";

import { Link } from "@/components/layout/router.client";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { useNotificationStream, type EventSourceFactory } from "@/hooks/use-notification-stream";
import type { NotificationPushEvent } from "@/lib/realtime/notification-events";
import { cn } from "@/shared/utils/cn";
import type { WidgetGridConfig } from "@/lib/widgets/types";

import {
  WidgetShell,
  WidgetStateView,
  hasWidgetState,
  type WidgetStateProps,
} from "./widget-shell";
import { safeWidgetHref } from "./widget-utils";

export interface ActivityFeedItem {
  id?: string;
  title: string;
  description?: string;
  kind?: string;
  /** Displayed verbatim when a string; formatted when a Date. */
  timestamp?: string | Date;
  href?: string;
}

export interface ActivityFeedWidgetProps extends WidgetStateProps {
  title: string;
  icon?: LucideIcon;
  subtitle?: string;
  action?: ReactNode;
  exportSlot?: ReactNode;
  items: readonly ActivityFeedItem[];
  /** Kinds offered as filter chips (C1 filterTypes). */
  filterTypes?: readonly string[];
  /** Subscribe to the B2 notification stream (default false). */
  live?: boolean;
  /** Stream factory override (tests). Stable reference required. */
  liveEventSourceFactory?: EventSourceFactory;
  /** Display cap across live + props items. Default 20. */
  maxItems?: number;
  gridConfig?: WidgetGridConfig;
  className?: string;
}

/** B2 hook mount point — mounted only while `live` is true. */
function LiveBridge({
  factory,
  onNotification,
}: {
  factory?: EventSourceFactory;
  onNotification: (event: NotificationPushEvent) => void;
}) {
  useNotificationStream({
    onNotification,
    ...(factory ? { eventSourceFactory: factory } : {}),
  });
  return null;
}

function pushToItem(event: NotificationPushEvent): ActivityFeedItem {
  return {
    id: event.id ?? `${event.createdAt}-${event.title}`,
    title: event.title,
    description: event.body ?? undefined,
    kind: event.kind,
    timestamp: event.createdAt,
  };
}

function formatTimestamp(timestamp: string | Date): string {
  if (timestamp instanceof Date) {
    return Number.isNaN(timestamp.getTime())
      ? "—"
      : timestamp.toLocaleString("en-IN", { dateStyle: "medium", timeStyle: "short" });
  }
  return timestamp;
}

export function ActivityFeedWidget({
  title,
  icon,
  subtitle,
  action,
  exportSlot,
  items,
  filterTypes,
  live = false,
  liveEventSourceFactory,
  maxItems = 20,
  loading,
  empty,
  error,
  onRetry,
  emptyTitle,
  emptyDescription,
  gridConfig,
  className,
}: ActivityFeedWidgetProps) {
  const [liveItems, setLiveItems] = useState<ActivityFeedItem[]>([]);
  const [selectedKind, setSelectedKind] = useState<string | null>(null);

  const handlePush = useCallback((event: NotificationPushEvent) => {
    const item = pushToItem(event);
    setLiveItems((prev) => {
      if (item.id && prev.some((p) => p.id === item.id)) return prev;
      return [item, ...prev];
    });
  }, []);

  const cap = Number.isFinite(maxItems) && maxItems >= 0 ? Math.floor(maxItems) : 20;
  // Effective kind (fix round 1, I2): a selection the current
  // filterTypes no longer offers falls back to All instead of
  // stranding the feed on a phantom filter.
  const effectiveKind =
    selectedKind !== null && filterTypes?.includes(selectedKind) ? selectedKind : null;
  // Filter by kind FIRST, then cap (I2): slicing before filtering
  // starved rare kinds beyond the cap window.
  const filtered =
    effectiveKind === null
      ? [...liveItems, ...items]
      : [...liveItems, ...items].filter((i) => i.kind === effectiveKind);
  const visible = filtered.slice(0, cap);
  const isEmpty = empty === true || visible.length === 0;
  const showState = hasWidgetState({ loading, error, empty: isEmpty });
  // Chips stay mounted while filtered-empty (I2 dead-end fix) so the
  // user can always return to All; they hide only for loading/error.
  const hasError = typeof error === "string" && error.trim() !== "";
  const showChips = Boolean(filterTypes && filterTypes.length > 0) && !loading && !hasError;

  return (
    <WidgetShell
      title={title}
      icon={icon}
      subtitle={subtitle}
      action={action}
      exportSlot={exportSlot}
      gridConfig={gridConfig}
      fallbackMinRows={3}
      className={className}
    >
      {live && <LiveBridge factory={liveEventSourceFactory} onNotification={handlePush} />}
      {showChips && filterTypes && (
        <div className="flex flex-wrap gap-1.5" role="group" aria-label="Filter activity by type">
          <Button
            type="button"
            size="sm"
            variant={effectiveKind === null ? "secondary" : "outline"}
            aria-pressed={effectiveKind === null}
            onClick={() => setSelectedKind(null)}
          >
            All
          </Button>
          {filterTypes.map((kind) => (
            <Button
              key={kind}
              type="button"
              size="sm"
              variant={effectiveKind === kind ? "secondary" : "outline"}
              aria-pressed={effectiveKind === kind}
              onClick={() => setSelectedKind(kind)}
            >
              {kind}
            </Button>
          ))}
        </div>
      )}
      {showState ? (
        <WidgetStateView
          title={title}
          loading={loading}
          error={error}
          onRetry={onRetry}
          empty={isEmpty}
          emptyTitle={emptyTitle}
          emptyDescription={emptyDescription}
        />
      ) : (
        <ul className="min-h-0 flex-1 space-y-1 overflow-y-auto">
          {visible.map((item, index) => {
            const row = (
              <>
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-sm font-medium">{item.title}</span>
                  {item.description ? (
                    <span className="text-muted-foreground block truncate text-xs">
                      {item.description}
                    </span>
                  ) : null}
                </span>
                {item.kind ? <Badge variant="neutral">{item.kind}</Badge> : null}
                {item.timestamp !== undefined ? (
                  <time className="text-muted-foreground shrink-0 text-xs tabular-nums">
                    {formatTimestamp(item.timestamp)}
                  </time>
                ) : null}
              </>
            );
            const key = item.id ?? `${index}-${item.title}`;
            const href = safeWidgetHref(item.href);
            return (
              <li key={key}>
                {href ? (
                  href.startsWith("/") ? (
                    <Link
                      to={href}
                      aria-label={item.title}
                      className={cn(
                        "hover:bg-muted/60 flex items-center gap-2 rounded-md px-2 py-2",
                        "focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring",
                      )}
                    >
                      {row}
                    </Link>
                  ) : (
                    <a
                      href={href}
                      target="_blank"
                      rel="noopener noreferrer"
                      aria-label={item.title}
                      className={cn(
                        "hover:bg-muted/60 flex items-center gap-2 rounded-md px-2 py-2",
                        "focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring",
                      )}
                    >
                      {row}
                    </a>
                  )
                ) : (
                  <div className="flex items-center gap-2 px-2 py-2">{row}</div>
                )}
              </li>
            );
          })}
        </ul>
      )}
    </WidgetShell>
  );
}
