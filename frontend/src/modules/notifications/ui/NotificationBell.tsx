"use client";

// Extracted verbatim from tenant-app.tsx in Wave 20 (W7 deferred item).
// The SSE subscription moved to useNotificationStream in B2 (behavior kept).
import { useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { Bell } from "lucide-react";
import {
  useMarkAllNotificationsRead,
  useMarkNotificationRead,
  useNotificationBell,
} from "@/modules/notifications/services/notification-queries";
import { notificationKeys } from "@/modules/notifications/services/notification-keys";
import { Link, navigate } from "@/components/layout/router.client";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Skeleton } from "@/components/ui/skeleton";
import { cn } from "@/shared/utils/cn";
import { timeAgo } from "@/shared/utils/format";
import { useNotificationStream } from "@/hooks/use-notification-stream";
import type { NotificationDTO } from "@/modules/notifications/types";

export function NotificationBell() {
  const qc = useQueryClient();
  const [open, setOpen] = useState(false);
  const { data, isLoading, error, refetch } = useNotificationBell(12);
  const markReadMutation = useMarkNotificationRead();
  const markAllMutation = useMarkAllNotificationsRead({ successMessage: false });

  // Realtime push (SSE hook, B2): the server pushes after persisting; we
  // invalidate the bell query so badge + rows reconcile from the DB (source
  // of truth). The 5-min poll above remains as the safety net for pushes
  // missed while disconnected. Parse + dedupe live in the hook.
  useNotificationStream({
    onNotification: () => {
      void qc.invalidateQueries({ queryKey: notificationKeys.root });
    },
  });
  const unread = data?.unread ?? 0;

  function markRead(id: string) {
    markReadMutation.mutate(id);
  }
  function markAll() {
    markAllMutation.mutate();
  }

  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger asChild>
        <button type="button" className="relative flex h-9 w-9 items-center justify-center rounded-lg text-muted-foreground transition-colors hover:bg-muted hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring max-sm:h-11 max-sm:w-11" aria-label={unread > 0 ? `Notifications, ${unread} unread` : "Notifications"}>
          <Bell className="h-5 w-5" aria-hidden="true" />
          {unread > 0 && (
            <span
              aria-label={`${unread} unread notification${unread === 1 ? "" : "s"}`}
              className="absolute -right-0.5 -top-0.5 flex h-4 min-w-4 items-center justify-center rounded-full bg-danger px-1 text-2xs font-bold text-danger-foreground"
            >
              <span aria-hidden="true">{unread > 9 ? "9+" : unread}</span>
              <span className="sr-only">
                {unread} unread notification{unread === 1 ? "" : "s"}
              </span>
            </span>
          )}
        </button>
      </PopoverTrigger>
      <PopoverContent align="end" aria-label="Notifications" className="w-[min(20rem,calc(100vw-1.5rem))] p-0">
        <div className="flex items-center justify-between border-b px-3 py-2.5">
          <p className="text-sm font-semibold">Notifications</p>
          {unread > 0 && (
            <button type="button" onClick={markAll} className="inline-flex items-center px-1 text-xs font-medium text-primary-strong hover:underline max-sm:min-h-11">
              Mark all read
            </button>
          )}
        </div>
        <div className="border-b px-3 py-2">
          <Link
            to="/app/notifications"
            className="inline-flex items-center text-xs font-medium text-primary-strong hover:underline max-sm:min-h-11"
            onClick={() => setOpen(false)}
          >
            View all notifications
          </Link>
        </div>
        <div className="max-h-80 overflow-y-auto">
          {isLoading ? (
            <div className="space-y-2 p-3" aria-hidden="true">
              <Skeleton className="h-12 w-full" />
              <Skeleton className="h-12 w-full" />
            </div>
          ) : error ? (
            <div className="p-3">
              <InlineErrorMessage message={(error as Error).message} error={error} onRetry={() => void refetch()} />
            </div>
          ) : (data?.rows ?? []).length === 0 ? (
            <p className="px-3 py-8 text-center text-sm text-muted-foreground">You are all caught up.</p>
          ) : null}
          {!isLoading && !error && (data?.rows ?? []).map((n) => (
            <button
              type="button"
              key={n.id}
              onClick={() => {
                void markRead(n.id);
                if (n.link) {
                  const target = n.link.startsWith("#") ? n.link.slice(1) : n.link;
                  // Only same-origin absolute paths: reject protocol-relative
                  // (//evil.com) and external URLs from server data.
                  if (target.startsWith("/") && !target.startsWith("//")) {
                    navigate(target);
                    setOpen(false);
                  }
                }
              }}
              className={cn("block w-full border-b px-3 py-2.5 text-left last:border-0 hover:bg-muted/60", !n.readAt && "bg-primary/5")}
            >
              <div className="flex items-start gap-2">
                {!n.readAt && <span className="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-primary" />}
                <div className="min-w-0 flex-1">
                  <p className="truncate text-sm font-medium">{n.title}</p>
                  {n.body && <p className="mt-0.5 line-clamp-2 text-xs text-muted-foreground">{n.body}</p>}
                  <p className="mt-1 text-xs text-muted-foreground">{timeAgo(n.createdAt)}</p>
                </div>
              </div>
            </button>
          ))}
        </div>
      </PopoverContent>
    </Popover>
  );
}
