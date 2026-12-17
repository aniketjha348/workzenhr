import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { cleanup, fireEvent, render, renderHook, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { toast } from "sonner";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import * as wfhApi from "@/modules/attendance/services/att-wfh-api";
import {
  useCreateWfhRequest,
  useDecideWfhRequest,
  useUpdateWfhPolicy,
} from "@/modules/attendance/services/att-wfh-queries";
import { WfhTab } from "@/modules/attendance/ui/AttendanceWfh";
import { essQuickActionsFor } from "@/modules/employees/services/ess-quick-actions";
import { quickActionsFor } from "@/modules/tenant-workspace/services/quick-actions";
import { resetConnectivityForTests } from "@/shared/utils/connectivity";

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  cleanup();
  while (restores.length) restores.pop()!();
  useSessionStore.setState({ me: null, status: "loading" });
  window.history.replaceState(null, "", "/");
  resetConnectivityForTests();
});

function makeWrapper() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return function Wrapper({ children }: { children: ReactNode }) {
    return <QueryClientProvider client={qc}>{children}</QueryClientProvider>;
  };
}

function setSession(permissions: string[], employeeId: string | null = "e1") {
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
        employeeId,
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
        features: { attendance: true },
        maintenance: null,
      },
      permissions,
      planModules: ["attendance"],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

const POLICY = {
  enabled: true,
  maxDaysPerRequest: 5,
  maxDaysPerMonth: 10,
  minNoticeDays: 1,
  allowHalfDay: true,
  requireReason: true,
};

const OWN_ROW = {
  id: "w1",
  tenantId: "t1",
  employeeId: "e1",
  employeeName: "Aarav Sharma",
  startDate: "2026-12-21",
  endDate: "2026-12-22",
  days: 2,
  halfDay: false,
  reason: "Home internet installation",
  status: "PENDING",
  approverEmail: null,
  reviewNote: null,
  decidedAt: null,
  createdAt: "2026-12-17T05:00:00Z",
  updatedAt: "2026-12-17T05:00:00Z",
};

const OTHER_ROW = {
  ...OWN_ROW,
  id: "w2",
  employeeId: "e2",
  employeeName: "Priya Nair",
  status: "PENDING",
  reason: "Family care",
};

describe("WFH API contracts (#64)", () => {
  test("list/builds query params and omits ALL status", async () => {
    const get = spyOn(api, "get").mockImplementation((async () => ({
      rows: [],
      total: 0,
      page: 1,
      pageSize: 15,
    })) as never);
    restores.push(() => get.mockRestore());

    await wfhApi.fetchWfhRequests({ scope: "mine", status: "ALL", page: 1, pageSize: 15 });
    expect(get).toHaveBeenCalledWith(
      "/api/v1/tenant/attendance/wfh/requests?scope=mine&page=1&pageSize=15"
    );
    await wfhApi.fetchWfhRequests({ scope: "all", status: "PENDING", page: 2, pageSize: 10 });
    expect(get).toHaveBeenCalledWith(
      "/api/v1/tenant/attendance/wfh/requests?scope=all&page=2&pageSize=10&status=PENDING"
    );
  });

  test("create, decide, cancel and policy payloads match the backend", async () => {
    const post = spyOn(api, "post").mockImplementation((async () => ({ request: OWN_ROW })) as never);
    const patch = spyOn(api, "patch").mockImplementation((async () => ({
      request: OWN_ROW,
      pendingApproval: false,
      nextLevel: null,
    })) as never);
    const put = spyOn(api, "put").mockImplementation((async () => ({ policy: POLICY })) as never);
    const get = spyOn(api, "get").mockImplementation((async () => ({ policy: POLICY })) as never);
    restores.push(() => post.mockRestore(), () => patch.mockRestore(), () => put.mockRestore(), () => get.mockRestore());

    await wfhApi.createWfhRequest({
      startDate: "2026-12-21",
      endDate: "2026-12-21",
      halfDay: true,
      reason: "  Home visit  ",
    });
    expect(post).toHaveBeenCalledWith("/api/v1/tenant/attendance/wfh/requests", {
      startDate: "2026-12-21",
      endDate: "2026-12-21",
      halfDay: true,
      reason: "Home visit",
    });
    await wfhApi.createWfhRequest({ startDate: "2026-12-21", endDate: "2026-12-22", reason: "   " });
    expect(post).toHaveBeenLastCalledWith("/api/v1/tenant/attendance/wfh/requests", {
      startDate: "2026-12-21",
      endDate: "2026-12-22",
      halfDay: false,
      reason: null,
    });

    await wfhApi.decideWfhRequest("w1", "approve", " ok ");
    expect(patch).toHaveBeenCalledWith("/api/v1/tenant/attendance/wfh/requests/w1", {
      action: "approve",
      note: "ok",
    });
    await wfhApi.decideWfhRequest("w1", "cancel");
    expect(patch).toHaveBeenLastCalledWith("/api/v1/tenant/attendance/wfh/requests/w1", {
      action: "cancel",
      note: null,
    });

    await wfhApi.fetchWfhPolicy();
    expect(get).toHaveBeenCalledWith("/api/v1/tenant/attendance/wfh/policy");
    await wfhApi.updateWfhPolicy({ maxDaysPerRequest: 3 });
    expect(put).toHaveBeenCalledWith("/api/v1/tenant/attendance/wfh/policy", { maxDaysPerRequest: 3 });
  });

  test("hooks invalidate the WFH root and approvals inbox and toast the decision", async () => {
    const post = spyOn(api, "post").mockImplementation((async () => ({ request: OWN_ROW })) as never);
    const patch = spyOn(api, "patch").mockImplementation((async () => ({
      request: { ...OWN_ROW, status: "APPROVED" },
      pendingApproval: false,
      nextLevel: null,
    })) as never);
    const success = spyOn(toast, "success").mockImplementation((() => "") as never);
    restores.push(
      () => post.mockRestore(),
      () => patch.mockRestore(),
      () => success.mockRestore()
    );
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
    const invalidate = spyOn(qc, "invalidateQueries");
    const wrapper = ({ children }: { children: ReactNode }) => (
      <QueryClientProvider client={qc}>{children}</QueryClientProvider>
    );

    const create = renderHook(() => useCreateWfhRequest(), { wrapper });
    await create.result.current.mutateAsync({ startDate: "2026-12-21", endDate: "2026-12-22" });
    expect(success).toHaveBeenCalledWith("Work from home request submitted.");
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ["att", "wfh"] });

    const decide = renderHook(() => useDecideWfhRequest(), { wrapper });
    await decide.result.current.mutateAsync({ id: "w1", action: "approve" });
    expect(success).toHaveBeenCalledWith("Work from home request approved.");
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ["approvals-inbox"] });

    const policy = renderHook(() => useUpdateWfhPolicy(), { wrapper });
    const put = spyOn(api, "put").mockImplementation((async () => ({ policy: POLICY })) as never);
    restores.push(() => put.mockRestore());
    await policy.result.current.mutateAsync({ enabled: false });
    expect(success).toHaveBeenCalledWith("Work from home policy saved.");
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ["att", "wfh", "policy"] });
  });

  test("quick actions expose Request WFH only with permission and entitlement", () => {
    expect(
      essQuickActionsFor(["attendance:request_wfh"], {}, ["attendance"]).map((a) => a.id)
    ).toContain("apply-wfh");
    expect(essQuickActionsFor(["ess:access"], {}, ["attendance"]).map((a) => a.id)).not.toContain(
      "apply-wfh"
    );
    expect(
      essQuickActionsFor(["attendance:request_wfh"], { attendance: false }, ["attendance"]).map(
        (a) => a.id
      )
    ).not.toContain("apply-wfh");
    const action = essQuickActionsFor(["attendance:request_wfh"], {}, ["attendance"]).find(
      (a) => a.id === "apply-wfh"
    );
    expect(action?.to).toBe("/app/attendance?tab=wfh&action=new");
    expect(
      quickActionsFor(["attendance:request_wfh"], { attendance: true }, ["attendance"]).some(
        (a) => a.to === "/app/attendance?tab=wfh&action=new"
      )
    ).toBe(true);
  });
});

describe("WFH tab UI (#64)", () => {
  test("employee deep link opens the request dialog, shows policy limits and can cancel", async () => {
    window.history.replaceState(null, "", "/app/attendance?tab=wfh&action=new");
    setSession(["ess:access", "attendance:request_wfh"]);
    const get = spyOn(api, "get").mockImplementation((async (url: string) => {
      if (url.startsWith("/api/v1/tenant/attendance/wfh/requests")) {
        return { rows: [OWN_ROW], total: 1, page: 1, pageSize: 15 };
      }
      if (url === "/api/v1/tenant/attendance/wfh/policy") return { policy: POLICY };
      throw new Error(`unexpected GET ${url}`);
    }) as never);
    const patch = spyOn(api, "patch").mockImplementation((async () => ({
      request: { ...OWN_ROW, status: "CANCELLED" },
      pendingApproval: false,
      nextLevel: null,
    })) as never);
    restores.push(() => get.mockRestore(), () => patch.mockRestore());

    render(<WfhTab />, { wrapper: makeWrapper() });

    expect(await screen.findByText("Request work from home")).toBeTruthy();
    expect(await screen.findByText(/Home internet installation/)).toBeTruthy();
    expect(await screen.findByText(/up to 5 day\(s\) per request, 10 day\(s\) per month/)).toBeTruthy();
    expect(get).toHaveBeenCalledWith(
      "/api/v1/tenant/attendance/wfh/requests?scope=mine&page=1&pageSize=15"
    );

    const row = screen.getByText(/Home internet installation/).closest("li") as HTMLElement;
    const rowCancel = Array.from(row.querySelectorAll("button")).find(
      (b) => b.textContent?.trim() === "Cancel"
    );
    fireEvent.click(rowCancel as HTMLButtonElement);
    await waitFor(() =>
      expect(patch).toHaveBeenCalledWith("/api/v1/tenant/attendance/wfh/requests/w1", {
        action: "cancel",
        note: null,
      })
    );
  });

  test("approver with settings:manage sees all requests, approve/reject and the policy dialog", async () => {
    window.history.replaceState(null, "", "/app/attendance?tab=wfh&scope=all");
    setSession(["ess:access", "attendance:approve_wfh", "settings:manage"], "e1");
    const get = spyOn(api, "get").mockImplementation((async (url: string) => {
      if (url.startsWith("/api/v1/tenant/attendance/wfh/requests")) {
        return { rows: [OTHER_ROW, OWN_ROW], total: 2, page: 1, pageSize: 15 };
      }
      if (url === "/api/v1/tenant/attendance/wfh/policy") return { policy: POLICY };
      throw new Error(`unexpected GET ${url}`);
    }) as never);
    const patch = spyOn(api, "patch").mockImplementation((async () => ({
      request: { ...OTHER_ROW, status: "APPROVED" },
      pendingApproval: false,
      nextLevel: null,
    })) as never);
    restores.push(() => get.mockRestore(), () => patch.mockRestore());

    render(<WfhTab />, { wrapper: makeWrapper() });

    expect(await screen.findByText(/Priya Nair · /)).toBeTruthy();
    expect(get).toHaveBeenCalledWith(
      "/api/v1/tenant/attendance/wfh/requests?scope=all&page=1&pageSize=15"
    );
    const approveButtons = screen.getAllByRole("button", { name: /Approve/ });
    fireEvent.click(approveButtons[0]);
    await waitFor(() =>
      expect(patch).toHaveBeenCalledWith("/api/v1/tenant/attendance/wfh/requests/w2", {
        action: "approve",
        note: null,
      })
    );

    // Own pending row gets Cancel (not Approve/Reject) — self-review is blocked server-side too.
    expect(screen.getByRole("button", { name: "Cancel" })).toBeTruthy();

    fireEvent.click(screen.getByRole("button", { name: /Policy/ }));
    expect(await screen.findByText("Work from home policy")).toBeTruthy();
  });

  test("users without WFH or approver permission do not see the policy control", async () => {
    window.history.replaceState(null, "", "/app/attendance?tab=wfh");
    setSession(["ess:access"], "e1");
    const get = spyOn(api, "get").mockImplementation((async (url: string) => {
      if (url.startsWith("/api/v1/tenant/attendance/wfh/requests")) {
        return { rows: [OWN_ROW], total: 1, page: 1, pageSize: 15 };
      }
      throw new Error(`unexpected GET ${url}`);
    }) as never);
    restores.push(() => get.mockRestore());

    render(<WfhTab />, { wrapper: makeWrapper() });
    expect(await screen.findByText(/Home internet installation/)).toBeTruthy();
    expect(screen.queryByRole("button", { name: /Request WFH/ })).toBeNull();
    expect(screen.queryByRole("button", { name: /Policy/ })).toBeNull();
    expect(screen.queryByRole("button", { name: "Approve" })).toBeNull();
  });
});
