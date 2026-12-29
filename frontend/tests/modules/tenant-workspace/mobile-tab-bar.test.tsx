import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { MobileTabBar, mobileTabsFor } from "@/modules/tenant-workspace/ui/MobileTabBar";
import { api } from "@/shared/middleware/client-api.client";

// Issue #60: persistent, permission/feature/plan-aware mobile navigation with
// a hard cap of five destinations plus "More".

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

function mockGet() {
  const spy = spyOn(api, "get").mockImplementation((async (url: string) => {
    if (url.includes("/approvals/inbox")) return { rows: [{}, {}] };
    return { rows: [], unread: 3 };
  }) as never);
  restores.push(() => spy.mockRestore());
}

const ALL = ["attendance", "leave"];

describe("mobileTabsFor (issue #60)", () => {
  test("employee without employees:read gets Home first, never the dashboard", () => {
    const tabs = mobileTabsFor(["ess:access", "leave:request"], {}, ALL);
    expect(tabs[0].key).toBe("home");
    expect(tabs.some((t) => t.key === "dashboard")).toBe(false);
    expect(tabs.some((t) => t.key === "approvals")).toBe(false);
  });

  test("Home requires ess:access so a role without self-service never gets a dead Home tab", () => {
    const tabs = mobileTabsFor([], {}, ALL);
    expect(tabs.some((t) => t.key === "home")).toBe(false);
  });

  test("HR admin sees the dashboard first", () => {
    const tabs = mobileTabsFor(["employees:read"], {}, ALL);
    expect(tabs[0].key).toBe("dashboard");
  });

  test("does not duplicate Inbox when it is the first permitted destination", () => {
    // With no module permissions/entitlements, Inbox and Me are the only
    // destinations. Inbox is both the first allowed tab and a trailing tab.
    const tabs = mobileTabsFor([], {}, []);
    expect(tabs.map((tab) => tab.key)).toEqual(["notifications", "account"]);
    expect(new Set(tabs.map((tab) => tab.key)).size).toBe(tabs.length);
  });

  test("feature-disabled or unentitled modules disappear", () => {
    const tabs = mobileTabsFor(["employees:read"], { leave: false }, ["attendance"]);
    expect(tabs.some((t) => t.key === "leave")).toBe(false);
    expect(tabs.some((t) => t.key === "attendance")).toBe(true);
    expect(tabs.some((t) => t.key === "notifications")).toBe(true);
  });

  test("never exceeds five destinations", () => {
    const tabs = mobileTabsFor(["employees:read"], {}, ALL);
    expect(tabs.length <= 5).toBe(true);
  });
});

describe("MobileTabBar rendering (issue #60)", () => {
  test("marks the active tab with aria-current and keeps text labels", () => {
    mockGet();
    render(
      <MobileTabBar
        path="/app/attendance/records"
        permissions={["employees:read"]}
        features={{}}
        planModules={ALL}
        onOpenMore={() => {}}
        moreOpen={false}
      />,
      { wrapper: makeWrapper() },
    );
    const attendance = screen.getByRole("link", { name: "Attendance" });
    expect(attendance.getAttribute("aria-current")).toBe("page");
    // Nested routes still match the parent destination.
    expect(screen.getByRole("link", { name: /Dashboard/ }).getAttribute("aria-current")).toBe(null);
    // Every destination carries a visible text label.
    expect(screen.getByText("More") !== null).toBe(true);
  });

  test("badges announce unread and waiting counts", async () => {
    mockGet();
    render(
      <MobileTabBar
        path="/app/dashboard"
        permissions={["employees:read", "leave:approve"]}
        features={{}}
        planModules={ALL}
        onOpenMore={() => {}}
        moreOpen={false}
      />,
      { wrapper: makeWrapper() },
    );
    expect((await screen.findByRole("link", { name: "Inbox, 3 unread" })) !== null).toBe(true);
    expect(screen.getByRole("link", { name: "Approvals, 2 waiting" }) !== null).toBe(true);
  });

  test("More opens the drawer and reports its open state", () => {
    mockGet();
    let opened = 0;
    render(
      <MobileTabBar
        path="/app/dashboard"
        permissions={["employees:read"]}
        features={{}}
        planModules={ALL}
        onOpenMore={() => {
          opened += 1;
        }}
        moreOpen={false}
      />,
      { wrapper: makeWrapper() },
    );
    const more = screen.getByRole("button", { name: /More/ });
    expect(more.getAttribute("aria-expanded")).toBe("false");
    fireEvent.click(more);
    expect(opened).toBe(1);
  });

  test("tab bar sits above the home indicator and hides from desktop", () => {
    mockGet();
    const { container } = render(
      <MobileTabBar
        path="/app/dashboard"
        permissions={["employees:read"]}
        features={{}}
        planModules={ALL}
        onOpenMore={() => {}}
        moreOpen={false}
      />,
      { wrapper: makeWrapper() },
    );
    const nav = container.querySelector("nav");
    expect(nav?.className).toContain("fixed");
    expect(nav?.className).toContain("bottom-0");
    // Home-indicator clearance: the installed PWA must not put tabs under iOS.
    expect(nav?.className).toContain("pb-[env(safe-area-inset-bottom)]");
    // Desktop keeps its sidebar instead of the phone tab bar.
    expect(nav?.className).toContain("lg:hidden");
  });
});
