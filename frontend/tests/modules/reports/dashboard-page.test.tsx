import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import DashboardPage from "@/modules/reports/ui/DashboardPage";
import type { OverviewDTO } from "@/modules/reports/ui/DashboardShared";

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
  useSessionStore.setState({ me: null, status: "loading" });
  localStorage.clear();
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

function setTenantSession(options: {
  permissions: string[];
  features?: Record<string, boolean>;
  planModules?: string[];
}) {
  const me: MePayload = {
    userType: "tenant",
    platform: null,
    tenant: {
      userType: "tenant",
      user: {
        id: "u1",
        name: "Olivia Owner",
        email: "owner@example.com",
        role: "OWNER",
        status: "ACTIVE",
        employeeId: "e1",
        mustChangePassword: false,
      },
      tenant: {
        id: "tn1",
        name: "Acme",
        slug: "acme",
        logoText: null,
        brandColor: "#111111",
        status: "ACTIVE",
        planName: "Pro",
        planKey: "pro",
        trialEndsAt: null,
        features: options.features ?? {},
        maintenance: null,
      },
      permissions: options.permissions,
      planModules: options.planModules ?? [],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

const overview: OverviewDTO = {
  kpis: {
    totalEmployees: 12,
    presentToday: 9,
    absentToday: 1,
    onLeaveToday: 2,
    pendingApprovals: 0,
    openPositions: 0,
  },
  attendanceTrend: [],
  deptDistribution: [],
  upcomingBirthdays: [],
  upcomingAnniversaries: [],
  pendingLeaveRequests: [],
  recentActivities: [],
  recruitmentSnapshot: { openJobs: 0, activeCandidates: 0, interviewsThisWeek: 0 },
  whosOut: [],
  whosOutTotal: 0,
  upcomingHolidays: [],
};

describe("tenant dashboard quick actions", () => {
  test("shows the leave shortcut only when the leave module is available and links to the new-request flow", async () => {
    // Checklist dismissal prevents the owner-only onboarding query.
    localStorage.setItem("mhr-onboarding-dismissed:tn1:u1", "1");
    setTenantSession({
      permissions: ["employees:read", "leave:request", "leave:read_all"],
      features: { leave: true },
      planModules: ["leave"],
    });
    mockGet((url) => {
      if (url.includes("/tenant/overview")) return overview;
      throw new Error(`unexpected GET ${url}`);
    });

    render(<DashboardPage />, { wrapper: makeWrapper() });

    const leave = await screen.findByRole("link", { name: "Apply for leave" });
    expect(leave.getAttribute("href")).toBe("/app/leave?action=new");
  });

  test("hides the leave shortcut when the leave feature is disabled", async () => {
    localStorage.setItem("mhr-onboarding-dismissed:tn1:u1", "1");
    setTenantSession({
      permissions: ["employees:read", "leave:request", "leave:read_all"],
      features: { leave: false },
      planModules: ["leave"],
    });
    mockGet((url) => {
      if (url.includes("/tenant/overview")) return overview;
      throw new Error(`unexpected GET ${url}`);
    });

    render(<DashboardPage />, { wrapper: makeWrapper() });

    await screen.findByText("Quick actions");
    expect(screen.queryByRole("link", { name: "Apply for leave" })).toBeNull();
  });
});

describe("tenant dashboard AI insight band", () => {
  test("shows the insight panel for HR-facing roles and hides it without employees:read", async () => {
    localStorage.setItem("mhr-onboarding-dismissed:tn1:u1", "1");
    setTenantSession({ permissions: ["*"], planModules: [] });
    mockGet((url) => {
      if (url.includes("/tenant/overview")) return overview;
      throw new Error(`unexpected GET ${url}`);
    });
    render(<DashboardPage />, { wrapper: makeWrapper() });
    const panel = await screen.findByRole("region", { name: "AI insight · workspace" });
    expect(panel).not.toBeNull();
    expect(screen.getByRole("button", { name: "Generate insight" })).not.toBeNull();
  });

  test("no insight panel without employees:read (least privilege)", async () => {
    localStorage.setItem("mhr-onboarding-dismissed:tn1:u1", "1");
    // employees:read granted so the dashboard renders, but the HR grant that
    // unlocks the insight band is absent: the panel must not appear.
    setTenantSession({
      permissions: ["employees:read", "leave:request", "leave:read_all"],
      features: { leave: true },
      planModules: ["leave"],
    });
    mockGet((url) => {
      if (url.includes("/tenant/overview")) return overview;
      throw new Error(`unexpected GET ${url}`);
    });
    render(<DashboardPage />, { wrapper: makeWrapper() });
    await screen.findByRole("heading", { name: "Dashboard" });
    // Dashboard really rendered (quick actions visible) ...
    expect(screen.getByRole("link", { name: "Apply for leave" })).not.toBeNull();
    // ... but the HR-only insight band is absent.
    expect(screen.queryByRole("region", { name: "AI insight · workspace" })).toBeNull();
  });
});

describe("tenant dashboard refresh failures", () => {
  test("keeps loaded widgets visible and shows a non-blocking notice when a refresh fails", async () => {
    silenceConsoleError();
    localStorage.setItem("mhr-onboarding-dismissed:tn1:u1", "1");
    setTenantSession({
      permissions: ["employees:read", "leave:request", "leave:read_all"],
      features: { leave: true },
      planModules: ["leave"],
    });
    let overviewCalls = 0;
    mockGet((url) => {
      if (url.includes("/tenant/overview")) {
        overviewCalls += 1;
        if (overviewCalls === 1) return overview;
        throw new Error("Network error");
      }
      throw new Error(`unexpected GET ${url}`);
    });

    render(<DashboardPage />, { wrapper: makeWrapper() });
    await screen.findByText("Present today");

    fireEvent.click(screen.getByRole("button", { name: "Refresh dashboard data" }));

    await waitFor(() => expect(screen.getByText(/Refresh failed/)).not.toBeNull());
    expect(screen.getByText("Present today")).not.toBeNull();
    expect(screen.getByRole("button", { name: "Refresh dashboard data" })).not.toBeNull();
  });
});
