"use client";

// Extracted verbatim from tenant-app.tsx in Wave 20 (W7 deferred item).
// The SSE subscription moved to useNotificationStream in B2 (behavior kept).
import { useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Bell } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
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
  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ["notifications"],
    queryFn: () => api.get<{ rows: NotificationDTO[]; unread: number }>("/api/v1/tenant/notifications?limit=12"),
    // 30s polling from every logged-in user is ~3.3k req/s at 100k users —
    // pure amplifier. 5 min interval + refetch on window focus instead;
    // action-driven invalidations keep the bell fresh in active use.
    refetchInterval: 300_000,
    refetchOnWindowFocus: true,
  });

  // Realtime push (SSE hook, B2): the server pushes after persisting; we
  // invalidate the bell query so badge + rows reconcile from the DB (source
  // of truth). The 5-min poll above remains as the safety net for pushes
  // missed while disconnected. Parse + dedupe live in the hook.
  useNotificationStream({
    onNotification: () => {
      void qc.invalidateQueries({ queryKey: ["notifications"] });
    },
  });
  const unread = data?.unread ?? 0;

  async function markRead(id: string) {
    try {
      await api.post(`/api/v1/tenant/notifications/${id}/read`);
      qc.invalidateQueries({ queryKey: ["notifications"] });
    } catch (err) {
      toast.error(err instanceof Error ? err.message : "Could not mark notification as read.");
    }
  }
  async function markAll() {
    try {
      await api.post("/api/v1/tenant/notifications/read-all");
      qc.invalidateQueries({ queryKey: ["notifications"] });
    } catch (err) {
      toast.error(err instanceof Error ? err.message : "Could not mark all notifications as read.");
    }
  }

  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger asChild>
        <button type="button" className="relative flex h-9 w-9 items-center justify-center rounded-md text-muted-foreground transition-colors hover:bg-accent hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring max-sm:h-11 max-sm:w-11" aria-label={unread > 0 ? `Notifications, ${unread} unread` : "Notifications"}>
          <Bell className="h-4 w-4" aria-hidden="true" />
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
      <PopoverContent align="end" className="w-80 p-0">
        <div className="flex items-center justify-between border-b px-3 py-2.5">
          <p className="text-sm font-semibold">Notifications</p>
          {unread > 0 && (
            <button type="button" onClick={markAll} className="text-xs font-medium text-primary hover:underline">
              Mark all read
            </button>
          )}
        </div>
        <div className="border-b px-3 py-2">
          <Link
            to="/app/notifications"
            className="text-xs font-medium text-primary hover:underline"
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
