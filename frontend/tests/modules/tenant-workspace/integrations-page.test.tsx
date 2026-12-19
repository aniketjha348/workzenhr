import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import IntegrationsPage from "@/modules/tenant-workspace/ui/integrations/IntegrationsPage";
import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";

// Issue #42: the directory must be truthful - only shipped integrations get
// an action, coming-soon entries never pretend, and health data is the same
// endpoint the setup surface uses.

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
  useSessionStore.setState({ me: null, status: "loading" });
});

function wrapper() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return function Wrapper({ children }: { children: ReactNode }) {
    return <QueryClientProvider client={qc}>{children}</QueryClientProvider>;
  };
}

function setSession(permissions: string[], planModules: string[] = ["attendance"]) {
  const me: MePayload = {
    userType: "tenant",
    platform: null,
    tenant: {
      userType: "tenant",
      user: {
        id: "u1",
        name: "Aarav Sharma",
        email: "aarav@acme.test",
        role: "HR_ADMIN",
        status: "ACTIVE",
        employeeId: "e1",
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
        features: {},
        maintenance: null,
      },
      permissions,
      planModules,
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

function mockDashboard() {
  const spy = spyOn(api, "get").mockImplementation((async (url: string) => {
    if (url === "/api/v1/tenant/attendance/biometric/dashboard") {
      return {
        totalDevices: 2,
        connectedDevices: 1,
        disconnectedDevices: 1,
        attentionDevices: 0,
        lastSyncAt: new Date(Date.now() - 3_600_000).toISOString(),
        appliedEvents: 10,
        failedEvents: 1,
        pendingEvents: 0,
        unmappedEvents: 0,
        conflictEvents: 0,
        totalConnectors: 1,
      };
    }
    throw new Error(`unexpected GET ${url}`);
  }) as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

describe("Integrations directory", () => {
  test("available integrations show real health and link into the shipped setup surface", async () => {
    setSession(["attendance:manage_devices", "notifications:manage_webhooks"]);
    mockDashboard();
    render(<IntegrationsPage />, { wrapper: wrapper() });

    expect(screen.getByText("Available now")).not.toBeNull();
    expect(await screen.findByText(/1\/2 devices connected/)).not.toBeNull();
    expect(screen.getByText(/last sync 1h ago/)).not.toBeNull();
    expect(screen.getByText(/1 failed punch event/)).not.toBeNull();
    expect(screen.getByRole("link", { name: "Manage devices" }).getAttribute("href"))
      .toBe("/app/attendance?tab=biometric");
    expect(screen.getByRole("link", { name: "Configure webhooks" }).getAttribute("href"))
      .toBe("/app/notifications?tab=webhooks");
  });

  test("coming-soon entries have no action and are labelled as roadmap", () => {
    setSession(["attendance:manage_devices"]);
    mockDashboard();
    render(<IntegrationsPage />, { wrapper: wrapper() });

    for (const name of ["Google Workspace", "Slack", "Jira", "Zoom", "WhatsApp alerts"]) {
      expect(screen.getByText(name)).not.toBeNull();
    }
    // No link or button inside the coming-soon grid beyond the real actions.
    // (The section heading is also "Coming soon"; badges are the spans.)
    const comingSoonBadges = screen.getAllByText("Coming soon").filter((el) => el.tagName === "SPAN");
    expect(comingSoonBadges.length).toBe(5);
    expect(screen.queryByRole("link", { name: /Google Workspace|Slack|Jira|Zoom|WhatsApp/ })).toBeNull();
  });

  test("without device permissions the card explains who can enable it and shows no health data", () => {
    setSession([]);
    const spy = mockDashboard();
    render(<IntegrationsPage />, { wrapper: wrapper() });

    expect(screen.getByText(/Needs the device-management permission/)).not.toBeNull();
    expect(screen.getByText(/Needs the webhook-management permission/)).not.toBeNull();
    expect(screen.queryByRole("link", { name: "Manage devices" })).toBeNull();
    expect(spy).not.toHaveBeenCalled();
  });

  test("attendance-disabled workspaces see a plan hint instead of the device link", () => {
    setSession(["attendance:manage_devices"], []);
    const spy = mockDashboard();
    render(<IntegrationsPage />, { wrapper: wrapper() });

    expect(screen.getByText(/Attendance is disabled for this workspace/)).not.toBeNull();
    expect(screen.queryByRole("link", { name: "Manage devices" })).toBeNull();
    expect(spy).not.toHaveBeenCalled();
  });

  test("platform-managed services are listed without connect actions", () => {
    setSession([]);
    render(<IntegrationsPage />, { wrapper: wrapper() });

    expect(screen.getByText("Email delivery")).not.toBeNull();
    expect(screen.getByText("Razorpay payments")).not.toBeNull();
    expect(screen.getAllByText("Platform-managed").length).toBe(2);
  });
});
