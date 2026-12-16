// SSE contract types for the EXISTING backend notification stream
// (ledger ruling P11: no Next.js SSE routes, no Redis — the Spring backend
// already owns this stream; this module only extracts its contract).
//
// Backend source of truth (read first, Task B1):
// - Endpoint: GET /api/v1/tenant/notifications/stream
//   NotificationsController.java:52 (@RequestMapping base),
//   :151-154 (@GetMapping "/stream", text/event-stream, session-derived
//   (tenantId,userId) — never client-supplied).
// - Event "connected", data `{"stream":"ok"}`, sent once on subscribe:
//   NotificationStreamServiceImpl.java:89.
// - Event "notification", data = JSON serialisation of the NotificationDTO
//   record (Impl:109,120-122); the SSE event id is also the notification id
//   when non-null (Impl:114,123-125). DTO fields — id, title, body, kind,
//   link, readAt, createdAt — NotificationDTO.java:6-14, mirrored by the
//   frontend NotificationDTO in src/modules/notifications/types.ts:5-13
//   (Instant fields serialise as ISO-8601 strings).
// - Heartbeat: SSE comment lines "keepalive" every 25s (Impl:172;
//   NotificationStreamService.java:48). Comments are never delivered to
//   EventSource listeners, so no handler exists for them. Stream TTL is
//   10 minutes (Service:45); the browser reconnects.
//
// This module is pure: no React, no EventSource, no I/O. The B2 hook wires
// EventSource to these types/helpers.

/** Relative stream path; open with credentials (Bell.tsx:35-37 precedent). */
export const NOTIFICATION_STREAM_PATH = "/api/v1/tenant/notifications/stream";

/** SSE event names emitted by NotificationStreamServiceImpl. */
export const NOTIFICATION_STREAM_EVENTS = {
  connected: "connected",
  notification: "notification",
} as const;

export type NotificationStreamEventName =
  (typeof NOTIFICATION_STREAM_EVENTS)[keyof typeof NOTIFICATION_STREAM_EVENTS];

/** Payload of the one-off "connected" event (Impl:89). */
export interface NotificationConnectedPayload {
  stream: "ok";
}

/**
 * One "notification" push payload = backend NotificationDTO JSON.
 * `id` is optional here (unlike the REST DTO) because the pre-existing Bell
 * consumer treated id-less pushes as handle-without-dedupe
 * (NotificationBell.tsx:40-45); the parser preserves that semantics.
 */
export interface NotificationPushEvent {
  id?: string;
  title: string;
  body: string | null;
  kind: string;
  link: string | null;
  readAt: string | null;
  createdAt: string;
}

/** Callbacks the B2 hook invokes for stream lifecycle + pushes. */
export interface NotificationStreamHandlers {
  onNotification: (event: NotificationPushEvent) => void;
  onConnected?: (payload: NotificationConnectedPayload) => void;
  onError?: (error: unknown) => void;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isStringOrNull(value: unknown): value is string | null {
  return value === null || typeof value === "string";
}

/**
 * Parse one "notification" event's `data` string into a typed push event.
 *
 * Malformed input -> null (never throws): non-JSON, non-object JSON,
 * missing/wrong-typed required fields, or `{"stream":"ok"}` (the connected
 * payload is not a push). Unknown fields are stripped so backend additions
 * stay forward-compatible. `id` is the sole optional field: missing, null,
 * or "" yields `id: undefined`; a present non-string id rejects the push.
 */
export function parseNotificationPush(raw: string): NotificationPushEvent | null {
  if (typeof raw !== "string") return null;

  let parsed: unknown;
  try {
    parsed = JSON.parse(raw);
  } catch {
    return null;
  }
  if (!isRecord(parsed)) return null;

  let id: string | undefined;
  const rawId = parsed.id;
  if (rawId !== undefined && rawId !== null) {
    if (typeof rawId !== "string") return null;
    id = rawId === "" ? undefined : rawId;
  }

  const { title, body, kind, link, readAt, createdAt } = parsed;
  if (typeof title !== "string") return null;
  if (!isStringOrNull(body)) return null;
  if (typeof kind !== "string") return null;
  if (!isStringOrNull(link)) return null;
  if (!isStringOrNull(readAt)) return null;
  if (typeof createdAt !== "string") return null;

  const event: NotificationPushEvent = { title, body, kind, link, readAt, createdAt };
  if (id !== undefined) event.id = id;
  return event;
}

/**
 * Dedupe predicate for push handling. Pure: reads `seen`, never mutates it.
 * Returns false only when `id` is a non-empty string already in `seen`;
 * id-less pushes (undefined/null/"") always return true, mirroring the Bell
 * (NotificationBell.tsx:41-46). The caller owns recording accepted ids and
 * any size-cap/eviction policy (the Bell clears its set past 200, :44) —
 * this helper deliberately encodes no cap.
 */
export function shouldHandlePush(seen: ReadonlySet<string>, id?: string | null): boolean {
  if (id === undefined || id === null || id === "") return true;
  return !seen.has(id);
}
