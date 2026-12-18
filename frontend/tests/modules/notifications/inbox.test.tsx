import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { resetConnectivityForTests } from "@/shared/utils/connectivity";
import InboxPage from "@/modules/notifications/ui/InboxPage";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  cleanup();
  while (restores.length) restores.pop()!();
  useSessionStore.setState({ me: null, status: "loading" });
  window.history.replaceState(null, "", "/");
  window.dispatchEvent(new Event("online"));
  resetConnectivityForTests();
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

function mockMethods() {
  const patch = spyOn(api, "patch").mockImplementation((async () => ({})) as never);
  const post = spyOn(api, "post").mockImplementation((async () => ({})) as never);
  restores.push(() => patch.mockRestore());
  restores.push(() => post.mockRestore());
  return { patch, post };
}

function setSession(permissions: string[]) {
  const me: MePayload = {
    userType: "tenant",
    platform: null,
    tenant: {
      userType: "tenant",
      user: {
        id: "u1",
        name: "Aarav Sharma",
        email: "aarav@acme.test",
        role: "MANAGER",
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
        features: { attendance: true, leave: true },
        maintenance: null,
      },
      permissions,
      planModules: ["attendance", "leave"],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

const INBOX_ROWS = [
  {
    id: "r1",
    entityType: "LEAVE_REQUEST",
    entityId: "l1",
    title: "Priya · Annual leave",
    detail: "20 Dec – 21 Dec · 2 days",
    level: 1,
    link: "/app/leave",
  },
  {
    id: "r2",
    entityType: "EXPENSE_CLAIM",
    entityId: "x1",
    title: "Rahul · Travel claim",
    detail: "₹4,200",
    level: 1,
    link: "/app/expenses",
  },
];

const NOTIFICATIONS = {
  rows: [
    {
      id: "n1",
      title: "Leave approved",
      body: "Your annual leave was approved.",
      kind: "LEAVE",
      link: "/app/leave",
      readAt: null,
      createdAt: "2026-12-17T05:00:00Z",
    },
    {
      id: "n2",
      title: "Payslip published",
      body: "November payslip is ready.",
      kind: "PAYROLL",
      link: null,
      readAt: "2026-12-16T05:00:00Z",
      createdAt: "2026-12-16T05:00:00Z",
    },
  ],
  unread: 1,
  total: 2,
  page: 1,
  pageSize: 20,
};

function baseGet(overrides: Record<string, unknown> = {}) {
  return (url: string) => {
    if (url in overrides) return overrides[url];
    if (url.startsWith("/api/v1/tenant/approvals/inbox")) return { rows: INBOX_ROWS };
    if (url.startsWith("/api/v1/tenant/notifications?")) return NOTIFICATIONS;
    throw new Error(`unexpected GET ${url}`);
  };
}

describe("Unified Inbox (#63)", () => {
  test("approver sees needs-action rows and can approve through the existing leave endpoint", async () => {
    window.history.replaceState(null, "", "/app/inbox?tab=needs-action");
    setSession(["ess:access", "leave:approve"]);
    mockGet(baseGet());
    const { patch } = mockMethods();
    render(<InboxPage />, { wrapper: makeWrapper() });

    expect(await screen.findByText("Priya · Annual leave")).toBeTruthy();
    expect(screen.getByText("Rahul · Travel claim")).toBeTruthy();
    expect(screen.getByText(/2 needs action/)).toBeTruthy();
    expect(screen.getByText(/1 unread/)).toBeTruthy();

    fireEvent.click(screen.getAllByRole("button", { name: "Approve" })[0]);
    expect(await screen.findByText("Approve this request?")).toBeTruthy();
    const approveButtons = screen.getAllByRole("button", { name: "Approve" });
    fireEvent.click(approveButtons[approveButtons.length - 1]);
    await waitFor(() =>
      expect(patch).toHaveBeenCalledWith("/api/v1/tenant/leave/requests/l1", { action: "approve" })
    );
    // Non-leave rows deep-link to their own module instead of duplicating a decision UI.
    expect(screen.getByRole("button", { name: /Review/ })).toBeTruthy();
    // Workflow builder stays on the Approvals page (permission-gated there).
    expect(screen.getByRole("link", { name: "Approvals" }).getAttribute("href")).toBe("/app/approvals");
    expect(screen.queryByRole("button", { name: /New workflow/ })).toBeNull();
  });

  test("updates tab lists notifications, marks read and follows the deep link", async () => {
    window.history.replaceState(null, "", "/app/inbox?tab=updates");
    setSession(["ess:access", "leave:approve"]);
    mockGet(baseGet());
    const { post } = mockMethods();
    render(<InboxPage />, { wrapper: makeWrapper() });

    expect(await screen.findByText("Leave approved")).toBeTruthy();
    expect(screen.getByText("Payslip published")).toBeTruthy();
    expect(screen.getByText("Unread")).toBeTruthy();

    // Mark all read uses the same endpoint as the notifications page.
    fireEvent.click(screen.getByRole("button", { name: /Mark all read/i }));
    await waitFor(() =>
      expect(post).toHaveBeenCalledWith("/api/v1/tenant/notifications/read-all")
    );

    // Clicking an unread update marks it read and follows its deep link.
    fireEvent.click(screen.getByRole("button", { name: /Leave approved/ }));
    await waitFor(() =>
      expect(post).toHaveBeenCalledWith("/api/v1/tenant/notifications/n1/read")
    );
    expect(window.location.pathname).toBe("/app/leave");
  });

  test("plain employee gets updates only and never calls the approvals inbox", async () => {
    window.history.replaceState(null, "", "/app/inbox");
    setSession(["ess:access", "leave:request"]);
    const get = mockGet(baseGet());
    mockMethods();
    render(<InboxPage />, { wrapper: makeWrapper() });

    expect(await screen.findByText("Leave approved")).toBeTruthy();
    expect(screen.queryByRole("tab", { name: "Needs action" })).toBeNull();
    expect(screen.queryByText(/needs action/)).toBeNull();
    expect(get.mock.calls.every(([url]) => !String(url).includes("/approvals/inbox"))).toBe(true);
  });

  test("offline state is explicit and pauses the updates fetch", async () => {
    window.history.replaceState(null, "", "/app/inbox?tab=updates");
    setSession(["ess:access", "leave:approve"]);
    const get = mockGet(baseGet());
    window.dispatchEvent(new Event("offline"));
    render(<InboxPage />, { wrapper: makeWrapper() });

    expect(await screen.findByText(/You're offline — updates may be out of date/)).toBeTruthy();
    expect(
      (get.mock.calls as unknown[][]).every(
        ([url]) => !String(url).startsWith("/api/v1/tenant/notifications?")
      )
    ).toBe(true);
  });

  test("bulk selection is level-locked and rejections require a note", async () => {
    window.history.replaceState(null, "", "/app/inbox?tab=needs-action");
    setSession(["ess:access", "leave:approve"]);
    mockGet(
      baseGet({
        "/api/v1/tenant/approvals/inbox": {
          rows: [
            {
              id: "r1", module: "LEAVE", entityType: "LEAVE_REQUEST", entityId: "l1",
              title: "Priya · Annual leave", detail: "2 days", level: 1,
              createdAt: "2026-12-18T05:00:00Z", link: "/app/leave",
            },
            {
              id: "r2", module: "LEAVE", entityType: "LEAVE_REQUEST", entityId: "l2",
              title: "Priya · Sick leave", detail: "1 day", level: 2,
              createdAt: "2026-12-17T05:00:00Z", link: "/app/leave",
            },
          ],
          incomingDelegations: [],
          outgoingDelegations: [],
        },
      })
    );
    const { patch } = mockMethods();
    render(<InboxPage />, { wrapper: makeWrapper() });

    fireEvent.click(await screen.findByRole("checkbox", { name: "Select Priya · Annual leave" }));
    // A different workflow level cannot join the same bulk decision.
    expect(
      (screen.getByRole("checkbox", { name: "Select Priya · Sick leave" }) as HTMLInputElement).disabled
    ).toBe(true);
    expect(screen.getByText(/Bulk actions are limited to Level 1/)).toBeTruthy();

    // Reject dialog: confirm stays disabled until a reason is typed.
    fireEvent.click(screen.getAllByRole("button", { name: "Reject" })[0]);
    expect(await screen.findByText("Reject this request?")).toBeTruthy();
    const rejectButtons = screen.getAllByRole("button", { name: "Reject" });
    const confirm = rejectButtons[rejectButtons.length - 1] as HTMLButtonElement;
    expect(confirm.disabled).toBe(true);
    fireEvent.change(screen.getByRole("textbox"), { target: { value: "Coverage clash" } });
    expect(confirm.disabled).toBe(false);
    fireEvent.click(confirm);
    await waitFor(() =>
      expect(patch).toHaveBeenCalledWith("/api/v1/tenant/leave/requests/l1", {
        action: "reject",
        note: "Coverage clash",
      })
    );
  });

  test("approvals error renders the shared inline error with retry", async () => {
    window.history.replaceState(null, "", "/app/inbox?tab=needs-action");
    setSession(["ess:access", "leave:approve"]);
    mockGet(
      baseGet({
        "/api/v1/tenant/approvals/inbox": null,
      })
    );
    const getSpy = spyOn(api, "get").mockImplementation((async (url: string) => {
      if (String(url).startsWith("/api/v1/tenant/approvals/inbox")) throw new Error("Inbox unavailable");
      if (String(url).startsWith("/api/v1/tenant/notifications?")) return NOTIFICATIONS;
      throw new Error(`unexpected ${url}`);
    }) as never);
    restores.push(() => getSpy.mockRestore());
    render(<InboxPage />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Inbox unavailable")).toBeTruthy();
    expect(screen.getByRole("button", { name: /Try again/i })).toBeTruthy();
  });
});
