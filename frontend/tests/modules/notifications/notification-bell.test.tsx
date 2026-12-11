import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { NotificationBell } from "@/modules/notifications/ui/NotificationBell";
import { api } from "@/shared/middleware/client-api.client";

// B2 characterization + a11y: Bell now consumes useNotificationStream (global
// EventSource stubbed here) and the unread badge exposes an SR-readable count
// ("N unread notification(s)") via sr-only text + aria-label, with the visual
// count hidden from AT. G-04: the trigger label itself is dynamic
// ("Notifications, N unread") and the popover separates loading/error/empty.

class FakeEventSource {
  constructor(
    public url: string,
    public init: { withCredentials: boolean },
  ) {}
  addEventListener() {}
  close() {}
}

const globals = globalThis as unknown as Record<string, unknown>;
const originalEventSource = globals.EventSource;
globals.EventSource = FakeEventSource;

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
  globals.EventSource = originalEventSource;
});

function makeWrapper() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return function Wrapper({ children }: { children: ReactNode }) {
    return <QueryClientProvider client={qc}>{children}</QueryClientProvider>;
  };
}

async function renderBellWithUnread(unread: number) {
  const spy = spyOn(api, "get").mockImplementation((async () => ({
    rows: [],
    unread,
  })) as never);
  restores.push(() => spy.mockRestore());
  return render(<NotificationBell />, { wrapper: makeWrapper() });
}

function mockBellGet(impl: () => Promise<unknown>) {
  const spy = spyOn(api, "get").mockImplementation((async () => impl()) as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

function silenceConsoleError() {
  const spy = spyOn(console, "error").mockImplementation(() => {});
  restores.push(() => spy.mockRestore());
}

describe("NotificationBell unread badge (B2 a11y)", () => {
  test("badge exposes 'N unread notifications' to screen readers (sr-only + aria-label), visual count aria-hidden", async () => {
    await renderBellWithUnread(3);
    const srText = await screen.findByText("3 unread notifications");
    expect(srText.className).toContain("sr-only");
    const badge = srText.parentElement;
    expect(badge?.getAttribute("aria-label")).toBe("3 unread notifications");
    const visual = badge?.querySelector("[aria-hidden='true']");
    expect(visual?.textContent).toBe("3");
    // G-04: trigger button accessible name carries the unread count.
    expect(screen.getByRole("button", { name: "Notifications, 3 unread" })).not.toBeNull();
  });

  test("singular: '1 unread notification'", async () => {
    await renderBellWithUnread(1);
    expect(await screen.findByText("1 unread notification")).not.toBeNull();
    expect(screen.getByRole("button", { name: "Notifications, 1 unread" })).not.toBeNull();
  });

  test("zero unread: no badge at all", async () => {
    await renderBellWithUnread(0);
    await waitFor(() =>
      expect(screen.getByRole("button", { name: "Notifications" })).not.toBeNull(),
    );
    expect(screen.queryByText(/unread notifications?/)).toBeNull();
  });
});

describe("NotificationBell G-04 — popover loading/error/empty separation", () => {
  test("error: popover shows error + Try again, never 'all caught up'", async () => {
    silenceConsoleError();
    mockBellGet(async () => {
      throw new Error("Bell boom");
    });
    render(<NotificationBell />, { wrapper: makeWrapper() });
    const trigger = await screen.findByRole("button", { name: "Notifications" });
    fireEvent.click(trigger);
    expect(await screen.findByText("Bell boom")).not.toBeNull();
    expect(screen.queryByRole("button", { name: "Try again" }) === null).toBe(false);
    expect(screen.queryByText("You are all caught up.") === null).toBe(true);
  });

  test("loading: popover shows skeleton, never 'all caught up'", async () => {
    mockBellGet(() => new Promise(() => {}));
    const { container } = render(<NotificationBell />, { wrapper: makeWrapper() });
    const trigger = screen.getByRole("button", { name: "Notifications" });
    fireEvent.click(trigger);
    await waitFor(() =>
      expect(container.ownerDocument.querySelector('[data-slot="skeleton"]') === null).toBe(false),
    );
    expect(screen.queryByText("You are all caught up.") === null).toBe(true);
  });

  test("empty success: popover shows 'all caught up' (characterization)", async () => {
    mockBellGet(async () => ({ rows: [], unread: 0 }));
    render(<NotificationBell />, { wrapper: makeWrapper() });
    const trigger = await screen.findByRole("button", { name: "Notifications" });
    fireEvent.click(trigger);
    expect(await screen.findByText("You are all caught up.")).not.toBeNull();
  });
});
