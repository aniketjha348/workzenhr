"use client";

// Compact bell + unread badge that opens the unified Inbox (#63). Shares the
// bell query key with NotificationBell (one cached request), without opening
// a second SSE stream.

import { Bell } from "lucide-react";
import { navigate } from "@/components/layout/router.client";
import { useNotificationBell } from "@/modules/notifications/services/notification-queries";

export function NotificationBadgeLink({ className }: { className?: string }) {
  const { data } = useNotificationBell(12);
  const unread = data?.unread ?? 0;
  return (
    <button
      type="button"
      onClick={() => navigate("/app/inbox?tab=updates")}
      aria-label={unread > 0 ? `Inbox, ${unread} unread` : "Inbox"}
      className={
        className ??
        "relative flex h-9 w-9 shrink-0 items-center justify-center rounded-md text-muted-foreground outline-none transition-colors hover:bg-accent hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
      }
    >
      <Bell className="h-4 w-4" aria-hidden="true" />
      {unread > 0 && (
        <span
          aria-hidden="true"
          className="absolute -right-0.5 -top-0.5 flex h-4 min-w-4 items-center justify-center rounded-full bg-danger px-1 text-2xs font-bold text-danger-foreground"
        >
          {unread > 9 ? "9+" : unread}
        </span>
      )}
    </button>
  );
}
