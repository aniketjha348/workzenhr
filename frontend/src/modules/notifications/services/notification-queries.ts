"use client";

// WorkZen HR — Notification query + mutation hooks.
//
// Shared by the topbar bell, the notifications page and the unified Inbox
// (#63). Every mutation invalidates the ["notifications"] root so unread
// counts reconcile everywhere (bell, ESS badge, Inbox, notifications page).

import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { notificationKeys } from "./notification-keys";
import * as notifApi from "./notification-api";
import type { BellNotificationsResponse, PagedNotifications } from "./notification-api";

export const NOTIFICATIONS_PAGE_SIZE = 20;

/** Newest notifications + unread count for the bell badge and mobile nav. */
export function useNotificationBell(limit = 12, { enabled = true }: { enabled?: boolean } = {}) {
  return useQuery<BellNotificationsResponse>({
    queryKey: notificationKeys.bell(limit),
    queryFn: () => notifApi.fetchBellNotifications(limit),
    enabled,
    // 30s polling from every logged-in user is ~3.3k req/s at 100k users —
    // pure amplifier. 5 min interval + refetch on window focus instead;
    // action-driven invalidations and SSE keep the bell fresh in active use.
    refetchInterval: 300_000,
    refetchOnWindowFocus: true,
  });
}

/** Paged notification feed (notifications page + Inbox "Updates"). */
export function useNotificationsFeed(
  unreadOnly: boolean,
  { pageSize = NOTIFICATIONS_PAGE_SIZE, enabled = true }: { pageSize?: number; enabled?: boolean } = {}
) {
  return useInfiniteQuery<PagedNotifications>({
    queryKey: notificationKeys.inbox(unreadOnly),
    queryFn: ({ pageParam }) => notifApi.fetchNotificationPage(pageParam as number, pageSize, unreadOnly),
    initialPageParam: 1,
    getNextPageParam: (last) =>
      last.page * last.pageSize < last.total ? last.page + 1 : undefined,
    enabled,
  });
}

export function useMarkNotificationRead() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => notifApi.markNotificationRead(id),
    onSuccess: () => void qc.invalidateQueries({ queryKey: notificationKeys.root }),
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useMarkAllNotificationsRead({
  successMessage = "All notifications marked as read",
}: { successMessage?: string | false } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: () => notifApi.markAllNotificationsRead(),
    onSuccess: () => {
      if (successMessage) toast.success(successMessage);
      void qc.invalidateQueries({ queryKey: notificationKeys.root });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}
