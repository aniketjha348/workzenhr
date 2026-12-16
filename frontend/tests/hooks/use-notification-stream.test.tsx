import { describe, expect, test } from "bun:test";
import { act, renderHook } from "@testing-library/react";

import {
  useNotificationStream,
  type EventSourceFactory,
  type EventSourceLike,
} from "@/hooks/use-notification-stream";
import type { NotificationPushEvent } from "@/lib/realtime/notification-events";

// B2: hook extracted from NotificationBell.tsx:33-52. Behavior preserved:
// EventSource("/api/v1/tenant/notifications/stream", {withCredentials:true}),
// "notification" pushes -> callback (Bell invalidates ["notifications"]),
// malformed pushes ignored, seen-id dedupe with ">200 -> clear" cap (Bell:44),
// cleanup closes. Fake EventSource factory injected (brief requirement).

type Listener = (event: { data?: unknown }) => void;

class FakeEventSource implements EventSourceLike {
  listeners = new Map<string, Listener[]>();
  closed = false;
  constructor(
    public url: string,
    public init: { withCredentials: boolean },
  ) {}
  addEventListener(type: string, listener: Listener) {
    const arr = this.listeners.get(type) ?? [];
    arr.push(listener);
    this.listeners.set(type, arr);
  }
  emit(type: string, data?: unknown) {
    for (const fn of this.listeners.get(type) ?? []) fn({ data });
  }
  close() {
    this.closed = true;
  }
}

const VALID = {
  id: "ntf_1",
  title: "Leave approved",
  body: "Your leave for Dec 25 was approved",
  kind: "LEAVE_APPROVED",
  link: "/app/leave/123",
  readAt: null,
  createdAt: "2026-12-11T10:15:30Z",
} as const;

function setup() {
  const instances: FakeEventSource[] = [];
  const factory: EventSourceFactory = (url, init) => {
    const es = new FakeEventSource(url, init);
    instances.push(es);
    return es;
  };
  const received: NotificationPushEvent[] = [];
  const errors: unknown[] = [];
  let opens = 0;
  const hook = renderHook(() =>
    useNotificationStream({
      onNotification: (event) => received.push(event),
      onOpen: () => {
        opens += 1;
      },
      onError: (error) => errors.push(error),
      eventSourceFactory: factory,
    }),
  );
  return { instances, received, errors, getOpens: () => opens, hook, es: instances[0] };
}

describe("useNotificationStream — connection (Bell.tsx:35-38 preserved)", () => {
  test("opens the backend stream path with credentials and listens to 'notification'", () => {
    const { instances, es } = setup();
    expect(instances.length).toBe(1);
    expect(es.url).toBe("/api/v1/tenant/notifications/stream");
    expect(es.init).toEqual({ withCredentials: true });
    expect(es.listeners.has("notification")).toBe(true);
  });

  test("onOpen/onError callbacks fire from the stream (cheap exposure, no hand-rolled backoff)", () => {
    const { es, getOpens, errors } = setup();
    act(() => es.emit("open"));
    expect(getOpens()).toBe(1);
    act(() => es.emit("error", "boom"));
    expect(errors.length).toBe(1);
    expect(errors[0]).toEqual({ data: "boom" });
  });

  test("cleanup on unmount closes the EventSource", () => {
    const { es, hook } = setup();
    expect(es.closed).toBe(false);
    hook.unmount();
    expect(es.closed).toBe(true);
  });
});

describe("useNotificationStream — push handling + dedupe (M1 accept wrapper)", () => {
  test("valid push reaches onNotification as the parsed B1 event", () => {
    const { es, received } = setup();
    act(() => es.emit("notification", JSON.stringify(VALID)));
    expect(received).toEqual([{ ...VALID }]);
  });

  test("duplicate push id is suppressed — accept wrapper records the id (M1)", () => {
    const { es, received } = setup();
    act(() => es.emit("notification", JSON.stringify(VALID)));
    act(() => es.emit("notification", JSON.stringify(VALID)));
    expect(received.length).toBe(1);
  });

  test("malformed pushes are ignored (never reach onNotification)", () => {
    const { es, received } = setup();
    act(() => es.emit("notification", "not-json"));
    act(() => es.emit("notification", '{"stream":"ok"}'));
    act(() => es.emit("notification", JSON.stringify({ id: "ntf_x" })));
    act(() => es.emit("notification", undefined));
    expect(received).toEqual([]);
  });

  test("id-less pushes are always handled, never deduped (Bell semantics)", () => {
    const { es, received } = setup();
    const { id: _dropped, ...withoutId } = VALID;
    act(() => es.emit("notification", JSON.stringify(withoutId)));
    act(() => es.emit("notification", JSON.stringify(withoutId)));
    expect(received.length).toBe(2);
    expect(received[0].id).toBeUndefined();
  });

  test("'>200 seen ids -> clear' cap preserved (Bell.tsx:44): ids accepted again after the clear", () => {
    const { es, received } = setup();
    for (let i = 1; i <= 201; i++) {
      act(() =>
        es.emit(
          "notification",
          JSON.stringify({ ...VALID, id: `ntf_${i}` }),
        ),
      );
    }
    expect(received.length).toBe(201);
    // The 201st add made size 201 > 200, so the set was cleared; ntf_1 is new again.
    act(() => es.emit("notification", JSON.stringify(VALID)));
    expect(received.length).toBe(202);
    expect(received[201].id).toBe("ntf_1");
  });

  test("latest onNotification is used after rerender without reconnecting", () => {
    const instances: FakeEventSource[] = [];
    const factory: EventSourceFactory = (url, init) => {
      const es = new FakeEventSource(url, init);
      instances.push(es);
      return es;
    };
    const labels: string[] = [];
    const { rerender } = renderHook(
      (props: { label: string }) =>
        useNotificationStream({
          onNotification: () => labels.push(props.label),
          eventSourceFactory: factory,
        }),
      { initialProps: { label: "first" } },
    );
    rerender({ label: "second" });
    expect(instances.length).toBe(1);
    act(() => instances[0].emit("notification", JSON.stringify(VALID)));
    expect(labels).toEqual(["second"]);
  });
});
