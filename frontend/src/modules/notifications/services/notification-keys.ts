// WorkZen HR — Notification query keys (single source of truth).
//
// Every notification cache sits under ["notifications"]: the bell, the
// notifications page feed and the unified Inbox. Invalidating the root
// refreshes all of them, and the SSE hook invalidates the same root.

export const notificationKeys = {
  root: ["notifications"] as const,
  /** Bell popover: newest N + unread count (unchanged key shape). */
  bell: (limit: number) => ["notifications", "bell", limit] as const,
  inboxRoot: () => ["notifications", "inbox"] as const,
  inbox: (unreadOnly: boolean) => ["notifications", "inbox", unreadOnly] as const,
} as const;
