import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import PlatformDashboard from "@/modules/platform-admin/ui/DashboardPage";

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
  useSessionStore.setState({ me: null, status: "loading" });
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

function setPlatformSession(role = "SUPER_ADMIN") {
  const me: MePayload = {
    userType: "platform",
    tenant: null,
    platform: {
      userType: "platform",
      user: { id: "me1", name: "Operator", email: "op@example.com", role, mustChangePassword: false },
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

const payload = {
  kpis: {
    totalTenants: 14,
    activeTenants: 11,
    suspendedTenants: 1,
    trialTenants: 2,
    totalEmployees: 320,
    totalUsers: 26,
    mrr: 125000,
    monthlyRevenue: 99000,
    newThisMonth: 3,
  },
  growth: [],
  planMix: [],
  recentTenants: [],
  recentAudit: [],
  demoRequests: { total: 0, latest: [] },
};

describe("platform dashboard status and refresh", () => {
  test("shows Loading (not Live) while the first snapshot is still loading", () => {
    setPlatformSession();
    mockGet((url) => {
      if (url.includes("/platform/dashboard")) return new Promise(() => {});
      if (url.includes("/platform/settings")) return { settings: { baseDomain: "workzenhr.example" } };
      throw new Error(`unexpected GET ${url}`);
    });

    render(<PlatformDashboard />, { wrapper: makeWrapper() });

    expect(screen.getByText("Loading")).not.toBeNull();
    expect(screen.queryByText("Live")).toBeNull();
    const refresh = screen.getByRole("button", { name: "Refresh dashboard" }) as HTMLButtonElement;
    expect(refresh.disabled).toBe(true);
  });

  test("a failed manual refresh keeps the snapshot visible with a retry notice", async () => {
    silenceConsoleError();
    setPlatformSession();
    let dashboardCalls = 0;
    mockGet((url) => {
      if (url.includes("/platform/dashboard")) {
        dashboardCalls += 1;
        if (dashboardCalls === 1) return payload;
        throw new Error("Network error");
      }
      if (url.includes("/platform/settings")) return { settings: { baseDomain: "workzenhr.example" } };
      throw new Error(`unexpected GET ${url}`);
    });

    render(<PlatformDashboard />, { wrapper: makeWrapper() });
    await screen.findByText("Live");
    expect(screen.getByText("Total tenants")).not.toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Refresh dashboard" }));

    await waitFor(() => expect(screen.getByRole("alert")).not.toBeNull());
    expect(screen.getByText(/Couldn't refresh/)).not.toBeNull();
    expect(screen.getByText("Live")).not.toBeNull();
    expect(screen.getByText("Total tenants")).not.toBeNull();
  });
});
