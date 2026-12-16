// Realtime notification stream hook (Task B2, ledger P11).
//
// Extracted from NotificationBell.tsx:33-52 — behavior preserved exactly:
// opens EventSource(NOTIFICATION_STREAM_PATH, { withCredentials: true }),
// every well-formed "notification" push (B1 parseNotificationPush) is
// deduped by id and handed to onNotification (the Bell invalidates
// ["notifications"] so badge + rows reconcile from the DB), malformed
// pushes are ignored, and unmount closes the source. The browser's
// EventSource auto-reconnects and the Bell's 5-min poll remains the
// safety net — no hand-rolled backoff here (B5 scope).
import { useEffect, useRef } from "react";
import {
  NOTIFICATION_STREAM_EVENTS,
  NOTIFICATION_STREAM_PATH,
  parseNotificationPush,
  shouldHandlePush,
} from "@/lib/realtime/notification-events";
import type { NotificationPushEvent } from "@/lib/realtime/notification-events";

/**
 * Structural subset of the DOM EventSource the hook needs. Real EventSource
 * satisfies it; tests inject a fake via the factory instead.
 */
export interface EventSourceLike {
  addEventListener(type: string, listener: (event: { data?: unknown }) => void): void;
  close(): void;
}

/** Creates a stream; defaults to the global EventSource constructor. */
export type EventSourceFactory = (
  url: string,
  init: { withCredentials: boolean },
) => EventSourceLike;

export interface UseNotificationStreamOptions {
  /** Called once per accepted (parsed, non-duplicate) push. */
  onNotification?: (event: NotificationPushEvent) => void;
  /** Called when the underlying stream opens (incl. auto-reconnects). */
  onOpen?: () => void;
  /** Called with the raw event when the stream errors; the browser retries. */
  onError?: (error: unknown) => void;
  /**
   * Stream constructor override (tests). Must be a stable reference —
   * a new factory identity reconnects the stream.
   */
  eventSourceFactory?: EventSourceFactory;
}

// Bell.tsx:44 precedent: past 200 seen ids the whole set is cleared.
const MAX_SEEN_PUSH_IDS = 200;

function defaultEventSourceFactory(
  url: string,
  init: { withCredentials: boolean },
): EventSourceLike {
  return new EventSource(url, init) as unknown as EventSourceLike;
}

/**
 * Subscribe to the backend notification stream for the component's lifetime.
 * Dedupe is encapsulated in a single local accept wrapper (B1 review M1):
 * check via shouldHandlePush, then record + cap, so no call site can
 * half-apply the pattern and forget `seen.add(id)`.
 */
export function useNotificationStream(options: UseNotificationStreamOptions = {}): void {
  // Latest-handlers ref: inline callbacks from callers (e.g. the Bell) must
  // not tear down and reopen the stream on every render.
  const handlersRef = useRef(options);
  useEffect(() => {
    handlersRef.current = options;
  });

  const seenPushIds = useRef<Set<string>>(new Set());
  const factory = options.eventSourceFactory ?? defaultEventSourceFactory;

  useEffect(() => {
    if (typeof window === "undefined") return;

    // M1: the one place check+record+cap happen together.
    const acceptPushId = (id?: string): boolean => {
      if (!shouldHandlePush(seenPushIds.current, id)) return false;
      if (id) {
        seenPushIds.current.add(id);
        if (seenPushIds.current.size > MAX_SEEN_PUSH_IDS) seenPushIds.current.clear();
      }
      return true;
    };

    let es: EventSourceLike;
    try {
      es = factory(NOTIFICATION_STREAM_PATH, { withCredentials: true });
    } catch {
      // No EventSource in this environment (SSR-adjacent/test) — the poll /
      // focus refetch reconciles, exactly as a missed push would.
      return;
    }

    es.addEventListener(NOTIFICATION_STREAM_EVENTS.notification, (e) => {
      const event = parseNotificationPush(e.data as string);
      if (!event) return; // malformed push — poll/focus refetch will reconcile
      if (!acceptPushId(event.id)) return;
      handlersRef.current.onNotification?.(event);
    });
    es.addEventListener("open", () => handlersRef.current.onOpen?.());
    es.addEventListener("error", (e) => handlersRef.current.onError?.(e));

    return () => es.close();
  }, [factory]);
}
