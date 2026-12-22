import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { ThemeProvider } from "next-themes";
import type { ReactNode } from "react";

import AccountPage from "@/modules/tenant-workspace/ui/account/AccountPage";
import { MobileTabBar } from "@/modules/tenant-workspace/ui/MobileTabBar";
import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  cleanup();
  while (restores.length) restores.pop()!();
  useSessionStore.setState({ me: null, status: "loading" });
  window.history.replaceState(null, "", "/");
});

function wrapper() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return function Wrapper({ children }: { children: ReactNode }) {
    return (
      <ThemeProvider attribute="class" defaultTheme="light" enableSystem={false}>
        <QueryClientProvider client={qc}>{children}</QueryClientProvider>
      </ThemeProvider>
    );
  };
}

function mockGet() {
  const spy = spyOn(api, "get").mockImplementation((async (url: string) => {
    if (url === "/api/v1/tenant/ess") {
      return {
        todayAttendance: null,
        balances: [],
        myRequests: [],
        payslips: [],
        announcements: [],
        holidays: [],
        profile: {
          employeeId: "e1",
          name: "Aarav Sharma",
          employeeCode: "ACME-0042",
          designation: "Software Engineer",
          department: "Engineering",
          joiningDate: "2024-04-01",
        },
      };
    }
    if (url === "/api/v1/tenant/employees/me/avatar/meta") {
      return { hasAvatar: false, contentType: null, updatedAt: null, url: null };
    }
    if (url === "/api/v1/auth/preferences") return { preferences: { theme: "light" } };
    if (url === "/api/v1/auth/mfa/status") return { enabled: false, pending: false };
    if (url === "/api/v1/tenant/notifications/preferences") return { prefs: {}, kinds: [] };
    if (url.startsWith("/api/v1/tenant/notifications?limit=")) return { rows: [], unread: 4 };
    if (url.startsWith("/api/v1/tenant/approvals/inbox")) return { rows: [] };
    throw new Error(`unexpected GET ${url}`);
  }) as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

function setSession(opts: { permissions: string[]; employeeId?: string | null } = { permissions: ["ess:access", "helpdesk:request"] }) {
  const me: MePayload = {
    userType: "tenant",
    platform: null,
    tenant: {
      userType: "tenant",
      user: {
        id: "u1",
        name: "Aarav Sharma",
        email: "aarav@acme.test",
        role: "EMPLOYEE",
        status: "ACTIVE",
        employeeId: opts.employeeId === undefined ? "e1" : opts.employeeId,
        mustChangePassword: false,
      },
      tenant: {
        id: "t1",
        name: "Acme Corp",
        slug: "acme",
        logoText: null,
        brandColor: "#059669",
        status: "ACTIVE",
        planName: "Growth",
        planKey: "growth",
        trialEndsAt: null,
        features: { attendance: true, leave: true, documents: true, payroll: true },
        maintenance: null,
      },
      permissions: opts.permissions,
      planModules: ["attendance", "leave", "documents", "payroll"],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

describe("Me / Profile hub (#62)", () => {
  test("profile hub groups identity, editable links and HR-managed details without fake controls", async () => {
    window.history.replaceState(null, "", "/app/account?tab=profile");
    setSession();
    mockGet();
    render(<AccountPage />, { wrapper: wrapper() });

    expect(await screen.findByText("Software Engineer · Engineering")).toBeTruthy();
    expect(screen.getByText("ACME-0042")).toBeTruthy();
    expect(screen.getAllByText("Acme Corp").length).toBeGreaterThan(0);

    // Editable-by-you section with direct access to the other account tabs.
    expect(screen.getByText("Editable by you")).toBeTruthy();
    expect(screen.getByRole("button", { name: /Sign-in & security/ })).toBeTruthy();
    expect(screen.getByRole("button", { name: /Preferences/ })).toBeTruthy();
    expect(screen.getByRole("button", { name: /Notifications/ })).toBeTruthy();

    // HR-managed fields are labelled; photo upload uses the live avatar API
    // while profile text fields remain HR-managed (no dead inline edit input).
    expect(screen.getAllByText("HR managed").length).toBeGreaterThanOrEqual(4);
    expect(document.querySelector('input[type="file"]')).not.toBeNull();
    expect(screen.getByRole("button", { name: /upload photo/i })).toBeTruthy();
    expect(screen.queryByRole("button", { name: /edit profile/i })).toBeNull();

    // HR-managed correction path: Helpdesk ticket deep link when permitted.
    const request = screen.getByRole("button", { name: /Request a change/ });
    fireEvent.click(request);
    expect(window.location.pathname).toBe("/app/helpdesk");
    expect(window.location.search).toBe("?action=new");
  });

  test("without helpdesk permission the HR-managed note points to the HR team", async () => {
    window.history.replaceState(null, "", "/app/account?tab=profile");
    setSession({ permissions: ["ess:access"] });
    mockGet();
    render(<AccountPage />, { wrapper: wrapper() });
    expect(await screen.findByText(/Contact your HR team/)).toBeTruthy();
    expect(screen.queryByRole("button", { name: /Request a change/ })).toBeNull();
  });

  test("editable-by-you cards switch tabs without a deep menu", async () => {
    window.history.replaceState(null, "", "/app/account?tab=profile");
    setSession();
    mockGet();
    render(<AccountPage />, { wrapper: wrapper() });

    fireEvent.click(await screen.findByRole("button", { name: /Sign-in & security/ }));
    expect(await screen.findByText("Two-factor authentication")).toBeTruthy();

    fireEvent.click(screen.getByRole("tab", { name: "Preferences" }));
    expect(await screen.findByRole("group", { name: "Theme" })).toBeTruthy();
  });

  test("shortcuts only appear for modules the user can open", async () => {
    window.history.replaceState(null, "", "/app/account?tab=profile");
    setSession({ permissions: ["ess:access"] });
    mockGet();
    render(<AccountPage />, { wrapper: wrapper() });
    await waitFor(() => expect(screen.getByText("Documents & tax")).toBeTruthy());
    expect(screen.getByRole("button", { name: "My documents" })).toBeTruthy();
    expect(screen.getByRole("button", { name: /Payslips/ })).toBeTruthy();
    expect(screen.getByRole("button", { name: /Tax declarations & certificates/ })).toBeTruthy();
  });

  test("bottom navigation exposes Home, Attendance, Inbox badge and Me on mobile", async () => {
    window.history.replaceState(null, "", "/app/inbox");
    setSession({ permissions: ["ess:access"] });
    mockGet();
    render(
      <MobileTabBar
        path="/app/inbox"
        permissions={["ess:access", "attendance:request_wfh"]}
        features={{ attendance: true, leave: true }}
        planModules={["attendance", "leave"]}
        onOpenMore={() => {}}
        moreOpen={false}
      />,
      { wrapper: wrapper() }
    );

    const nav = screen.getByRole("navigation", { name: "Mobile navigation" });
    const links = Array.from(nav.querySelectorAll("a"));
    const labels = links.map((a) => a.textContent?.trim() ?? "");
    expect(labels).toContain("Home");
    expect(labels).toContain("Attendance");
    expect(labels).toContain("Inbox");
    expect(labels).toContain("Me");
    expect(links.length).toBeLessThanOrEqual(5);
    expect(screen.getByRole("link", { name: /Home/ }).getAttribute("href")).toBe("/app/ess");
    expect(screen.getByRole("link", { name: /Inbox/ }).getAttribute("href")).toBe("/app/inbox");
    expect(screen.getByRole("link", { name: /Inbox/ }).getAttribute("aria-current")).toBe("page");
    expect(screen.getByRole("link", { name: /Me/ }).getAttribute("href")).toBe("/app/account");
    expect(await screen.findByRole("link", { name: /Inbox, 4 unread/ })).toBeTruthy();
  });
});
