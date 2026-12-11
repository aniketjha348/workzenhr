import { describe, expect, test } from "bun:test";

import {
  NOTIFICATION_STREAM_EVENTS,
  NOTIFICATION_STREAM_PATH,
  parseNotificationPush,
  shouldHandlePush,
  type NotificationPushEvent,
  type NotificationStreamHandlers,
} from "@/lib/realtime/notification-events";
import type { NotificationDTO } from "@/modules/notifications/types";

// Backend contract (verified first, per Task B1 brief / ledger P11):
// - GET /api/v1/tenant/notifications/stream (NotificationsController.java:52,151)
// - event "connected" with data {"stream":"ok"}
//   (NotificationStreamServiceImpl.java:89)
// - event "notification" with data = JSON of NotificationDTO record
//   (NotificationStreamServiceImpl.java:109,120-122; DTO fields in
//   NotificationDTO.java:6-14, mirrored by frontend NotificationDTO)
// - heartbeat is an SSE comment "keepalive" (Impl:172), never a data event.
const VALID = {
  id: "ntf_1",
  title: "Leave approved",
  body: "Your leave for Dec 25 was approved",
  kind: "LEAVE_APPROVED",
  link: "/app/leave/123",
  readAt: null,
  createdAt: "2026-12-11T10:15:30Z",
} as const;

const VALID_RAW = JSON.stringify(VALID);

describe("backend contract constants", () => {
  test("event names match NotificationStreamServiceImpl (connected:89, notification:121)", () => {
    expect(NOTIFICATION_STREAM_EVENTS).toEqual({
      connected: "connected",
      notification: "notification",
    });
  });

  test("stream path matches NotificationsController base (:52) + /stream (:151)", () => {
    expect(NOTIFICATION_STREAM_PATH).toBe("/api/v1/tenant/notifications/stream");
  });
});

describe("parseNotificationPush — valid payloads", () => {
  test("parses a full backend NotificationDTO payload exactly", () => {
    expect(parseNotificationPush(VALID_RAW)).toEqual({ ...VALID });
  });

  test("accepts null body/link/readAt (unread push) and a readAt timestamp", () => {
    const unread = parseNotificationPush(
      JSON.stringify({ ...VALID, body: null, link: null, readAt: null }),
    );
    expect(unread).toEqual({ ...VALID, body: null, link: null, readAt: null });

    const read = parseNotificationPush(
      JSON.stringify({ ...VALID, readAt: "2026-12-11T10:20:00Z" }),
    );
    expect(read?.readAt).toBe("2026-12-11T10:20:00Z");
  });

  test("push event is shape-compatible with the frontend NotificationDTO", () => {
    const event = parseNotificationPush(VALID_RAW)!;
    // Compile-time equivalence: every DTO field is carried by the push.
    const dto: NotificationDTO = { ...event, id: event.id ?? "" };
    expect(dto.createdAt).toBe(VALID.createdAt);
  });

  test("strips unknown fields instead of passing them through", () => {
    const result = parseNotificationPush(
      JSON.stringify({ ...VALID, tenantId: "t-9", extra: "x" }),
    );
    expect(result).toEqual({ ...VALID });
    expect(Object.keys(result!).sort()).toEqual(
      ["body", "createdAt", "id", "kind", "link", "readAt", "title"].sort(),
    );
  });
});

describe("parseNotificationPush — missing id (Bell semantics: handle, no dedupe)", () => {
  test("missing id still parses, with id undefined", () => {
    const { id: _dropped, ...withoutId } = VALID;
    const result = parseNotificationPush(JSON.stringify(withoutId));
    expect(result).not.toBeNull();
    expect(result!.id).toBeUndefined();
    expect(result!.title).toBe(VALID.title);
  });

  test("null or empty-string id is treated as missing", () => {
    expect(parseNotificationPush(JSON.stringify({ ...VALID, id: null }))?.id).toBeUndefined();
    expect(parseNotificationPush(JSON.stringify({ ...VALID, id: "" }))?.id).toBeUndefined();
  });
});

describe("parseNotificationPush — malformed input returns null, never throws", () => {
  test("malformed JSON", () => {
    for (const raw of ["", "   ", "not-json", "{", '{"id":}', "undefined", "{invalid}"]) {
      expect(parseNotificationPush(raw)).toBeNull();
    }
  });

  test("non-object JSON", () => {
    for (const raw of ["null", "42", "true", '"hello"', "[1,2,3]", "[]"]) {
      expect(parseNotificationPush(raw)).toBeNull();
    }
  });

  test("the connected payload is not a notification push", () => {
    expect(parseNotificationPush('{"stream":"ok"}')).toBeNull();
  });

  test("non-string runtime input", () => {
    expect(parseNotificationPush(null as unknown as string)).toBeNull();
    expect(parseNotificationPush(undefined as unknown as string)).toBeNull();
    expect(parseNotificationPush(42 as unknown as string)).toBeNull();
  });

  test("wrong field types are rejected", () => {
    const cases: Array<Record<string, unknown>> = [
      { ...VALID, id: 123 },
      { ...VALID, id: { nested: true } },
      { ...VALID, title: 42 },
      { ...VALID, kind: null },
      { ...VALID, createdAt: 123 },
      { ...VALID, body: 42 },
      { ...VALID, link: false },
      { ...VALID, readAt: 1700000000 },
    ];
    for (const payload of cases) {
      expect(parseNotificationPush(JSON.stringify(payload))).toBeNull();
    }
  });

  test("missing required fields (all backend DTO fields except id) are rejected", () => {
    for (const key of ["title", "body", "kind", "link", "readAt", "createdAt"] as const) {
      const payload: Record<string, unknown> = { ...VALID };
      delete payload[key];
      expect(parseNotificationPush(JSON.stringify(payload))).toBeNull();
    }
    expect(parseNotificationPush("{}")).toBeNull();
  });
});

describe("shouldHandlePush — pure dedupe predicate ('>200' cap stays in the hook)", () => {
  test("unseen id is handled, seen id is a duplicate", () => {
    const seen = new Set<string>(["ntf_1"]);
    expect(shouldHandlePush(seen, "ntf_2")).toBe(true);
    expect(shouldHandlePush(seen, "ntf_1")).toBe(false);
  });

  test("missing/empty id is always handled (cannot be deduped)", () => {
    const seen = new Set<string>(["ntf_1"]);
    expect(shouldHandlePush(seen, undefined)).toBe(true);
    expect(shouldHandlePush(seen, null)).toBe(true);
    expect(shouldHandlePush(seen, "")).toBe(true);
    expect(shouldHandlePush(seen)).toBe(true);
  });

  test("does not mutate the seen set (caller records accepted ids)", () => {
    const seen = new Set<string>(["ntf_1"]);
    shouldHandlePush(seen, "ntf_2");
    shouldHandlePush(seen, "ntf_1");
    shouldHandlePush(seen, undefined);
    expect([...seen]).toEqual(["ntf_1"]);
  });

  test("no size cap in the helper: >200 entries do not change the verdict", () => {
    const seen = new Set<string>(Array.from({ length: 201 }, (_, i) => `id-${i}`));
    expect(shouldHandlePush(seen, "id-200")).toBe(false);
    expect(shouldHandlePush(seen, "id-new")).toBe(true);
  });

  test("intended hook flow: check, record, then duplicate is rejected", () => {
    const seen = new Set<string>();
    const first = "ntf_9";
    expect(shouldHandlePush(seen, first)).toBe(true);
    seen.add(first); // hook-side recording (+ its own >200 cap policy, per Bell.tsx:44)
    expect(shouldHandlePush(seen, first)).toBe(false);
  });
});

describe("NotificationStreamHandlers (typed wiring contract for the B2 hook)", () => {
  test("onNotification receives the parsed push event", () => {
    const received: NotificationPushEvent[] = [];
    const handlers: NotificationStreamHandlers = {
      onNotification: (event) => {
        received.push(event);
      },
    };
    const parsed = parseNotificationPush(VALID_RAW)!;
    handlers.onNotification(parsed);
    expect(received).toEqual([{ ...VALID }]);
  });
});
