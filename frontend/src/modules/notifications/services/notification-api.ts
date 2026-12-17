// WorkZen HR — Notification endpoints (pure functions, no React).

import { api } from "@/shared/middleware/client-api.client";
import type { NotificationDTO } from "@/modules/notifications/types";

export interface BellNotificationsResponse {
  rows: NotificationDTO[];
  unread: number;
}

export interface PagedNotifications {
  rows: NotificationDTO[];
  unread: number;
  total: number;
  page: number;
  pageSize: number;
}

export function fetchBellNotifications(limit: number) {
  return api.get<BellNotificationsResponse>(`/api/v1/tenant/notifications?limit=${limit}`);
}

export function fetchNotificationPage(page: number, pageSize: number, unreadOnly: boolean) {
  return api.get<PagedNotifications>(
    `/api/v1/tenant/notifications?page=${page}&pageSize=${pageSize}${unreadOnly ? "&unreadOnly=true" : ""}`
  );
}

export function markNotificationRead(id: string) {
  return api.post(`/api/v1/tenant/notifications/${id}/read`);
}

export function markAllNotificationsRead() {
  return api.post("/api/v1/tenant/notifications/read-all");
}
