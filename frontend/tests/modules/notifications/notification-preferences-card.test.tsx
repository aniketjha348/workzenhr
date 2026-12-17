import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { NotificationPreferencesCard } from "@/modules/notifications/ui/NotificationPreferencesCard";
import { api } from "@/shared/middleware/client-api.client";

// Issue #57: the card used to render null while loading and on error, so the
// Notifications tab / My Account > Notifications section appeared blank with
// no explanation and no way to recover.

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
});

function makeWrapper() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return function Wrapper({ children }: { children: ReactNode }) {
    return <QueryClientProvider client={qc}>{children}</QueryClientProvider>;
  };
}

function mockGet(handler: (url: string) => unknown) {
  const spy = spyOn(api, "get").mockImplementation((async (url: string) => handler(url)) as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

function silenceConsoleError() {
  const spy = spyOn(console, "error").mockImplementation(() => {});
  restores.push(() => spy.mockRestore());
}

describe("NotificationPreferencesCard — pending and error states (issue #57)", () => {
  test("pending shows a loading placeholder instead of nothing", () => {
    // Never resolves: keeps the query in its pending state.
    mockGet(() => new Promise(() => {}));
    render(<NotificationPreferencesCard />, { wrapper: makeWrapper() });
    const status = screen.getByRole("status", { name: "Loading notification preferences" });
    expect(status !== null).toBe(true);
    expect(screen.queryByText("Notification preferences") === null).toBe(true);
  });

  test("error shows an explanation and Try again refetches", async () => {
    silenceConsoleError();
    let calls = 0;
    mockGet(() => {
      calls += 1;
      throw new Error("Preferences boom");
    });
    render(<NotificationPreferencesCard />, { wrapper: makeWrapper() });
    const retry = await screen.findByRole("button", { name: "Try again" });
    const before = calls;
    fireEvent.click(retry);
    await new Promise((r) => setTimeout(r, 20));
    expect(calls).toBeGreaterThan(before);
  });

  test("resolved data still renders the switch list", async () => {
    mockGet(() => ({ prefs: {}, kinds: ["LEAVE", "PAYROLL"] }));
    render(<NotificationPreferencesCard />, { wrapper: makeWrapper() });
    expect((await screen.findByText("Leave")) !== null).toBe(true);
    expect(screen.getByText("Payroll") !== null).toBe(true);
  });
});
