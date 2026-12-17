import { afterEach, beforeEach, describe, expect, test } from "bun:test";
import { act, fireEvent, render, screen } from "@testing-library/react";

import { OfflineBanner } from "@/components/layout/OfflineBanner";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { DataTable } from "@/components/shared/DataTable";
import { RECONNECTED_NOTICE_MS, resetConnectivityForTests } from "@/shared/utils/connectivity";

// Issue #34 — global offline banner + error surfaces that distinguish
// connectivity failures from server failures.

const originalMatchMedia = window.matchMedia;
const originalSetTimeout = globalThis.setTimeout;
let scheduled: { fn: () => void; ms: number } | null = null;

beforeEach(() => {
  resetConnectivityForTests();
  scheduled = null;
  window.matchMedia = ((query: string) => ({
    matches: true,
    media: query,
    onchange: null,
    addListener: () => {},
    removeListener: () => {},
    addEventListener: () => {},
    removeEventListener: () => {},
    dispatchEvent: () => false,
  })) as typeof window.matchMedia;
  globalThis.setTimeout = ((fn: () => void, ms?: number) => {
    scheduled = { fn, ms: ms ?? 0 };
    return 1 as unknown as ReturnType<typeof setTimeout>;
  }) as typeof globalThis.setTimeout;
});

afterEach(() => {
  resetConnectivityForTests();
  window.matchMedia = originalMatchMedia;
  globalThis.setTimeout = originalSetTimeout;
});

describe("OfflineBanner", () => {
  test("is hidden while online", () => {
    render(<OfflineBanner />);
    expect(screen.queryByRole("status")).toBeNull();
  });

  test("shows a polite offline status, then a transient Back online confirmation", () => {
    render(<OfflineBanner />);

    act(() => {
      window.dispatchEvent(new Event("offline"));
    });
    const offline = screen.getByRole("status");
    expect(offline.getAttribute("aria-live")).toBe("polite");
    expect(offline.getAttribute("data-connectivity")).toBe("offline");
    expect(offline.textContent).toMatch(/offline/i);

    act(() => {
      window.dispatchEvent(new Event("online"));
    });
    const reconnected = screen.getByRole("status");
    expect(reconnected.getAttribute("data-connectivity")).toBe("reconnected");
    expect(reconnected.textContent).toMatch(/Back online/i);
    expect(scheduled?.ms).toBe(RECONNECTED_NOTICE_MS);

    act(() => {
      scheduled!.fn();
    });
    expect(screen.queryByRole("status")).toBeNull();
  });
});

describe("InlineErrorMessage connectivity vs server copy", () => {
  test("network errors get a No connection message and retry still works", () => {
    let retried = 0;
    render(
      <InlineErrorMessage
        message="Couldn't load employees."
        error={{ status: 0, code: "NETWORK_ERROR", message: "Network error" }}
        onRetry={() => {
          retried += 1;
        }}
      />,
    );
    expect(screen.getByRole("alert")).not.toBeNull();
    expect(screen.getByText("No connection")).not.toBeNull();
    expect(screen.getByText(/Check your connection and try again/)).not.toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(retried).toBe(1);
  });

  test("server errors get a Server error message", () => {
    render(<InlineErrorMessage message="Boop" error={{ status: 502, message: "Bad Gateway" }} />);
    expect(screen.getByText("Server error")).not.toBeNull();
    expect(screen.getByText(/our end/i)).not.toBeNull();
  });

  test("plain string message without an error object behaves as before", () => {
    render(<InlineErrorMessage message="Couldn't load this list" />);
    expect(screen.getByText("Something went wrong")).not.toBeNull();
    expect(screen.getByText("Couldn't load this list")).not.toBeNull();
  });
});

describe("DataTable error state copy", () => {
  const columns = [{ key: "name", header: "Name" }];

  test("boolean error keeps the caller's default copy", () => {
    render(<DataTable columns={columns} rows={[]} rowKey={(r: { name: string }) => r.name} error />);
    expect(screen.getByText("Couldn't load this list")).not.toBeNull();
  });

  test("network error object shows connectivity copy", () => {
    render(
      <DataTable
        columns={columns}
        rows={[]}
        rowKey={(r: { name: string }) => r.name}
        error={{ status: 0, code: "NETWORK_ERROR", message: "Network error" }}
      />,
    );
    expect(screen.getByText("No connection")).not.toBeNull();
    expect(screen.getByText(/Check your connection and try again/)).not.toBeNull();
  });

  test("server error object shows server copy", () => {
    render(
      <DataTable
        columns={columns}
        rows={[]}
        rowKey={(r: { name: string }) => r.name}
        error={{ status: 500, message: "Internal Server Error" }}
      />,
    );
    expect(screen.getByText("Server error")).not.toBeNull();
  });
});
