import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import EssPage from "@/modules/employees/ui/EssPage";
import { essQuickActionsFor } from "@/modules/employees/services/ess-quick-actions";
import { canApproveAny } from "@/modules/approvals/services/approval-queries";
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

function setSession(opts: {
  permissions: string[];
  features?: Record<string, boolean>;
  planModules?: string[];
  employeeId?: string | null;
}) {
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
        features: opts.features ?? { attendance: true, leave: true, payroll: true, documents: true },
        maintenance: null,
      },
      permissions: opts.permissions,
      planModules: opts.planModules ?? ["attendance", "leave", "payroll", "documents"],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

const ALL_EMPLOYEE_PERMS = [
  "ess:access",
  "leave:request",
  "helpdesk:request",
  "expenses:request",
];

const ESS_SUMMARY = {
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

function schedule(overrides: Record<string, unknown> = {}) {
  return {
    timezone: "Asia/Kolkata",
    today: "2026-12-17",
    days: [
      {
        date: "2026-12-17",
        dayOfWeek: "THURSDAY",
        state: "SHIFT",
        shift: {
          id: "s1",
          name: "General",
          startTime: "09:00",
          endTime: "18:00",
          breakMinutes: 60,
          expectedMinutes: 540,
          shiftType: "FIXED",
          overnight: false,
          defaultShift: false,
        },
        holidayName: null,
        source: "EMPLOYEE_ASSIGNMENT",
        shiftChanged: false,
      },
    ],
    ...overrides,
  };
}

function baseGet(overrides: Record<string, unknown> = {}) {
  return (url: string) => {
    if (url in overrides) return overrides[url];
    if (url === "/api/v1/tenant/ess") return ESS_SUMMARY;
    if (url.startsWith("/api/v1/tenant/attendance/my-schedule")) return schedule();
    if (url.startsWith("/api/v1/tenant/notifications")) return { rows: [], unread: 3 };
    if (url.startsWith("/api/v1/tenant/approvals/inbox")) return { rows: [] };
    if (url.startsWith("/api/v1/tenant/ess/team")) {
      return { members: [], attendanceVisible: false, present: 0, absent: 0, onLeave: 0, pendingRequests: 0 };
    }
    if (url.startsWith("/api/v1/tenant/attendance/summary")) {
      return { totals: { present: 12, late: 1, absent: 2, onLeave: 1 } };
    }
    throw new Error(`unexpected GET ${url}`);
  };
}

describe("essQuickActionsFor (#61)", () => {
  test("filters by permission, feature flag and plan module", () => {
    const full = essQuickActionsFor(ALL_EMPLOYEE_PERMS, {}, ["attendance", "leave", "payroll", "documents"]);
    expect(full.map((a) => a.id)).toEqual([
      "apply-leave",
      "attendance-correction",
      "payslip",
      "helpdesk",
      "expense",
      "documents",
      "schedule",
    ]);
    expect(full.find((a) => a.id === "apply-leave")?.to).toBe("/app/leave?action=new");
    expect(full.find((a) => a.id === "attendance-correction")?.to).toBe(
      "/app/attendance?tab=corrections&action=new"
    );
    expect(full.find((a) => a.id === "payslip")?.to).toBe("/app/payroll?tab=mine");

    const noLeavePerm = essQuickActionsFor(
      ALL_EMPLOYEE_PERMS.filter((p) => p !== "leave:request"),
      {},
      ["attendance", "leave", "payroll", "documents"]
    );
    expect(noLeavePerm.some((a) => a.id === "apply-leave")).toBe(false);

    const leaveOff = essQuickActionsFor(ALL_EMPLOYEE_PERMS, { leave: false }, [
      "attendance", "leave", "payroll", "documents",
    ]);
    expect(leaveOff.some((a) => a.id === "apply-leave")).toBe(false);

    const notOnPlan = essQuickActionsFor(ALL_EMPLOYEE_PERMS, {}, ["attendance"]);
    expect(notOnPlan.map((a) => a.id)).toEqual([
      "attendance-correction",
      "helpdesk",
      "expense",
      "schedule",
    ]);
  });

  test("canApproveAny only matches approver permissions (or wildcard)", () => {
    expect(canApproveAny(["ess:access", "leave:request"])).toBe(false);
    expect(canApproveAny(["leave:approve"])).toBe(true);
    expect(canApproveAny(["attendance:approve_corrections"])).toBe(true);
    expect(canApproveAny(["*"])).toBe(true);
  });
});

describe("ESS Home command centre (#61)", () => {
  test("employee sees workday card, quick actions, and no manager widgets", async () => {
    window.history.replaceState(null, "", "/app/ess");
    setSession({ permissions: ALL_EMPLOYEE_PERMS });
    mockGet(baseGet());
    render(<EssPage />, { wrapper: makeWrapper() });

    await waitFor(() => expect(screen.getByText("Quick actions")).toBeTruthy());
    expect(screen.getByRole("link", { name: /Apply leave/i }).getAttribute("href")).toBe("/app/leave?action=new");
    expect(screen.getByRole("link", { name: /View payslip/i }).getAttribute("href")).toBe("/app/payroll?tab=mine");
    expect(screen.getByRole("link", { name: /Attendance correction/i }).getAttribute("href")).toBe(
      "/app/attendance?tab=corrections&action=new"
    );
    expect(screen.getByRole("link", { name: /Submit expense/i }).getAttribute("href")).toBe("/app/expenses?action=new");
    expect(screen.getByRole("link", { name: /My documents/i }).getAttribute("href")).toBe("/app/documents");
    // Workday card + today's shift block.
    expect(await screen.findByText("Today at work")).toBeTruthy();
    await waitFor(() => expect(screen.getByText("General · 09:00–18:00 · 9h")).toBeTruthy());
    // Header: account avatar link + inbox badge (unread 3).
    expect(screen.getByRole("link", { name: "My account" }).getAttribute("href")).toBe("/app/account");
    expect(screen.getByRole("button", { name: "Inbox, 3 unread" })).toBeTruthy();
    // Manager-only widgets are absent for a plain employee.
    expect(screen.queryByText("For managers")).toBeNull();
    expect(screen.queryByText("Team attendance today")).toBeNull();
    expect(screen.queryByText(/Approvals waiting on you/)).toBeNull();
  });

  test("quick actions drop actions the user cannot use", async () => {
    window.history.replaceState(null, "", "/app/ess");
    setSession({
      permissions: ["ess:access"],
      features: { attendance: true, leave: false, payroll: false, documents: false },
      planModules: ["attendance"],
    });
    mockGet(baseGet());
    render(<EssPage />, { wrapper: makeWrapper() });
    await waitFor(() => expect(screen.getByText("Quick actions")).toBeTruthy());
    expect(screen.queryByRole("link", { name: /Apply leave/i })).toBeNull();
    expect(screen.queryByRole("link", { name: /View payslip/i })).toBeNull();
    expect(screen.queryByRole("link", { name: /Raise helpdesk ticket/i })).toBeNull();
    expect(screen.getByRole("link", { name: /Attendance correction/i })).toBeTruthy();
  });

  test("manager widgets appear only with the relevant permissions", async () => {
    window.history.replaceState(null, "", "/app/ess");
    setSession({
      permissions: ["ess:access", "leave:request", "attendance:read_all", "leave:approve", "employees:read"],
    });
    mockGet(
      baseGet({
        "/api/v1/tenant/approvals/inbox": {
          rows: [
            { id: "r1", entityType: "LEAVE_REQUEST", entityId: "l1", title: "Priya · Annual leave", detail: "2 days", level: 1, link: "/app/leave" },
          ],
        },
      })
    );
    render(<EssPage />, { wrapper: makeWrapper() });
    await waitFor(() => expect(screen.getByText("For managers")).toBeTruthy());
    expect(screen.getByText("Team attendance today")).toBeTruthy();
    await waitFor(() => expect(screen.getByText("12")).toBeTruthy());
    expect(screen.getByText(/Approvals waiting on you/)).toBeTruthy();
    await waitFor(() => expect(screen.getByText("Priya · Annual leave")).toBeTruthy());
  });

  test("a user with approver permission but no attendance:read_all gets only the approvals widget", async () => {
    window.history.replaceState(null, "", "/app/ess");
    setSession({ permissions: ["ess:access", "leave:approve"] });
    mockGet(baseGet());
    render(<EssPage />, { wrapper: makeWrapper() });
    await waitFor(() => expect(screen.getByText("For managers")).toBeTruthy());
    expect(screen.queryByText("Team attendance today")).toBeNull();
    expect(screen.getByText(/Approvals waiting on you/)).toBeTruthy();
  });

  test("manager sees the team pulse roster, on-leave and pending requests", async () => {
    window.history.replaceState(null, "", "/app/ess");
    setSession({ permissions: ["ess:access", "attendance:read_all"] });
    mockGet(
      baseGet({
        "/api/v1/tenant/ess/team": {
          members: [
            {
              employeeId: "emp-2", name: "Priya Patel", employeeCode: "EMP-0002",
              designation: "SDE", department: "Engineering", employmentStatus: "ACTIVE",
              attendanceStatus: "PRESENT", onLeaveTypeName: null, pendingLeaveCount: 2,
            },
            {
              employeeId: "emp-3", name: "Rahul Shah", employeeCode: "EMP-0003",
              designation: "QA", department: "Engineering", employmentStatus: "ACTIVE",
              attendanceStatus: null, onLeaveTypeName: "Casual Leave", pendingLeaveCount: 0,
            },
          ],
          attendanceVisible: true, present: 1, absent: 0, onLeave: 1, pendingRequests: 2,
        },
      })
    );
    render(<EssPage />, { wrapper: makeWrapper() });

    await waitFor(() => expect(screen.getByText("Team pulse")).toBeTruthy());
    expect(screen.getByText("Priya Patel")).toBeTruthy();
    expect(screen.getByText("Rahul Shah")).toBeTruthy();
    expect(screen.getByText("Casual Leave")).toBeTruthy();
    expect(screen.getByText("2 pending")).toBeTruthy();
    expect(screen.getByRole("button", { name: "Open Priya Patel" })).toBeTruthy();
  });
});
