import { afterEach, describe, expect, test } from "bun:test";

import {
  RECONNECTED_NOTICE_MS,
  getConnectivityState,
  getServerConnectivitySnapshot,
  resetConnectivityForTests,
  subscribeConnectivity,
} from "@/shared/utils/connectivity";
import { queryClient } from "@/shared/utils/query-client.client";
import {
  getErrorKind,
  isNetworkError,
  isServerError,
  resolveErrorCopy,
} from "@/shared/utils/error-copy";

// Issue #34 — connectivity tracking, query retry policy and network-vs-server
// error classification.

afterEach(() => {
  resetConnectivityForTests();
});

describe("connectivity store", () => {
  test("starts online on the server snapshot and transitions offline -> reconnected -> online", () => {
    expect(getServerConnectivitySnapshot()).toBe("online");
    resetConnectivityForTests();
    expect(getConnectivityState()).toBe("online");

    let listeners = 0;
    const unsubscribe = subscribeConnectivity(() => {
      listeners += 1;
    });

    window.dispatchEvent(new Event("offline"));
    expect(getConnectivityState()).toBe("offline");

    // Capture the reconnect notice timer so the test does not wait 4s.
    const originalSetTimeout = globalThis.setTimeout;
    let scheduled: { fn: () => void; ms: number } | null = null;
    globalThis.setTimeout = ((fn: () => void, ms?: number) => {
      scheduled = { fn, ms: ms ?? 0 };
      return 1 as unknown as ReturnType<typeof setTimeout>;
    }) as typeof globalThis.setTimeout;
    try {
      window.dispatchEvent(new Event("online"));
      expect(getConnectivityState()).toBe("reconnected");
      expect(scheduled).not.toBeNull();
      expect(scheduled!.ms).toBe(RECONNECTED_NOTICE_MS);
      scheduled!.fn();
      expect(getConnectivityState()).toBe("online");
    } finally {
      globalThis.setTimeout = originalSetTimeout;
    }

    expect(listeners).toBeGreaterThanOrEqual(3);
    unsubscribe();
  });
});

describe("queryClient offline/retry configuration", () => {
  const queries = queryClient.getDefaultOptions().queries!;

  test("pauses when offline and resumes on reconnect", () => {
    expect(queries.networkMode).toBe("online");
  });

  test("retries transient network/5xx errors with exponential backoff but never 4xx", () => {
    const retry = queries.retry as (failureCount: number, error: unknown) => boolean;
    expect(retry(0, { status: 0, code: "NETWORK_ERROR" })).toBe(true);
    expect(retry(1, { status: 503 })).toBe(true);
    expect(retry(2, { status: 503 })).toBe(false);
    expect(retry(0, { status: 401 })).toBe(false);
    expect(retry(0, { status: 404 })).toBe(false);
    expect(retry(0, { status: 422 })).toBe(false);
  });

  test("retryDelay doubles and caps at 8s", () => {
    const delay = queries.retryDelay as (attempt: number) => number;
    expect(delay(0)).toBe(1000);
    expect(delay(1)).toBe(2000);
    expect(delay(3)).toBe(8000);
    expect(delay(10)).toBe(8000);
  });
});

describe("error classification + copy", () => {
  test("classifies network vs server vs client errors", () => {
    expect(getErrorKind({ status: 0, code: "NETWORK_ERROR" })).toBe("network");
    expect(getErrorKind({ code: "TIMEOUT" })).toBe("network");
    expect(getErrorKind("TypeError: Failed to fetch")).toBe("network");
    expect(getErrorKind(new Error("Request timed out"))).toBe("network");
    expect(getErrorKind({ status: 503 })).toBe("server");
    expect(getErrorKind({ code: "INVALID_RESPONSE" })).toBe("server");
    expect(getErrorKind({ status: 403, message: "Forbidden" })).toBe("client");
    expect(getErrorKind("just some message")).toBe("unknown");
    expect(isNetworkError({ code: "NETWORK_ERROR" })).toBe(true);
    expect(isServerError({ status: 500 })).toBe(true);
  });

  test("resolveErrorCopy produces distinct connectivity and server copy", () => {
    const offline = resolveErrorCopy({ error: { status: 0, code: "NETWORK_ERROR", message: "Network error" } });
    expect(offline.kind).toBe("network");
    expect(offline.title).toBe("No connection");
    expect(offline.description).toMatch(/connection/i);

    const server = resolveErrorCopy({ error: { status: 500, message: "Internal Server Error" } });
    expect(server.kind).toBe("server");
    expect(server.title).toBe("Server error");
    expect(server.description).toMatch(/our end/i);

    const unknown = resolveErrorCopy({ message: "Couldn't load this list" });
    expect(unknown.kind).toBe("unknown");
    expect(unknown.title).toBe("Something went wrong");
    expect(unknown.description).toBe("Couldn't load this list");
  });

  test("explicit overrides win over inferred copy", () => {
    const copy = resolveErrorCopy({
      error: { status: 500 },
      titleOverride: "Custom title",
      descriptionOverride: "Custom description",
    });
    expect(copy.title).toBe("Custom title");
    expect(copy.description).toBe("Custom description");
  });
});
