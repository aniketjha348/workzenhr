import { createElement, type ReactNode } from "react";
import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { act, renderHook, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import { api } from "@/shared/middleware/client-api.client";
import { leaveKeys, leaveSharedKeys } from "@/modules/leave/services/leave-keys";
import * as leaveApi from "@/modules/leave/services/leave-api";
import type { LeaveTypeWriteBody } from "@/modules/leave/services/leave-api";
import { useLeaveHistory, useReviewLeaveRequest } from "@/modules/leave/services/leave-queries";

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
});

function spyOnMethod<K extends "get" | "post" | "patch" | "del">(method: K, impl: (...args: never[]) => unknown) {
  const spy = spyOn(api, method).mockImplementation(impl as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

function makeWrapper(qc: QueryClient) {
  return function Wrapper({ children }: { children: ReactNode }) {
    return createElement(QueryClientProvider, { client: qc }, children);
  };
}

describe("leave query-key factory", () => {
  test("every module key sits under the single leave root", () => {
    const moduleKeys = [
      leaveKeys.types(),
      leaveKeys.balances(),
      leaveKeys.requests(),
      leaveKeys.myRequests(),
      leaveKeys.allRequests("APPROVED"),
      leaveKeys.calendar("2026-12"),
      leaveKeys.blackouts(),
    ];
    for (const key of moduleKeys) expect(key[0]).toBe("leave");
    expect(leaveKeys.myRequests()).toEqual(["leave", "requests", "mine"]);
    expect(leaveKeys.allRequests("PENDING")).toEqual(["leave", "requests", "all", "PENDING"]);
    expect(leaveKeys.calendar("2026-12")).toEqual(["leave", "calendar", "2026-12"]);
  });

  test("cross-module keys stay identical to their owners' keys", () => {
    expect(leaveSharedKeys.holidays("2026")).toEqual(["att", "holidays", "2026"]);
    expect(leaveSharedKeys.tenantSettings()).toEqual(["tenant-settings"]);
    expect(leaveSharedKeys.organization()).toEqual(["tenant", "organization"]);
  });
});

describe("leave endpoints", () => {
  test("history URL omits status for ALL and appends it otherwise", async () => {
    const get = spyOnMethod("get", () => Promise.resolve({ rows: [], total: 0 }));
    await leaveApi.fetchLeaveHistory("ALL");
    expect(get.mock.calls[0][0]).toBe("/api/v1/tenant/leave/requests?scope=all&page=1&pageSize=50");
    await leaveApi.fetchLeaveHistory("APPROVED");
    expect(get.mock.calls[1][0]).toBe(
      "/api/v1/tenant/leave/requests?scope=all&page=1&pageSize=50&status=APPROVED"
    );
  });

  test("blackouts normalise bare-array, envelope and missing payloads", async () => {
    const make = (id: string) => ({ id, leaveTypeId: null, dateFrom: "2026-12-01", dateTo: "2026-12-02", reason: "Freeze" });
    const get = spyOnMethod("get", () => Promise.resolve([]));
    get.mockResolvedValueOnce([make("b1")] as never);
    expect(await leaveApi.fetchLeaveBlackouts()).toEqual([make("b1")]);
    get.mockResolvedValueOnce({ data: [make("b2")] } as never);
    expect(await leaveApi.fetchLeaveBlackouts()).toEqual([make("b2")]);
    get.mockResolvedValueOnce({} as never);
    expect(await leaveApi.fetchLeaveBlackouts()).toEqual([]);
  });

  test("calendar, holidays and org options hit their module endpoints", async () => {
    const get = spyOnMethod("get", () => Promise.resolve({}));
    await leaveApi.fetchLeaveCalendar("2026-12");
    await leaveApi.fetchLeaveHolidays("2026");
    await leaveApi.fetchOrganizationOptions();
    expect(get.mock.calls.map((c) => c[0])).toEqual([
      "/api/v1/tenant/leave/calendar?month=2026-12",
      "/api/v1/tenant/attendance/holidays?year=2026",
      "/api/v1/tenant/organization",
    ]);
  });

  test("leave-type writes choose POST on create and PATCH on edit", async () => {
    const post = spyOnMethod("post", () => Promise.resolve({}));
    const patch = spyOnMethod("patch", () => Promise.resolve({}));
    const body = { name: "Annual" } as LeaveTypeWriteBody;
    await leaveApi.saveLeaveType(null, body);
    expect(post).toHaveBeenCalledWith("/api/v1/tenant/leave/types", body);
    await leaveApi.saveLeaveType("t1", body);
    expect(patch).toHaveBeenCalledWith("/api/v1/tenant/leave/types/t1", body);
  });

  test("review and cancel send the action in the request body", async () => {
    const patch = spyOnMethod("patch", () => Promise.resolve({}));
    await leaveApi.reviewLeaveRequest("r1", "approve", "ok");
    expect(patch.mock.calls[0]).toEqual([
      "/api/v1/tenant/leave/requests/r1",
      { action: "approve", note: "ok" },
    ]);
    await leaveApi.cancelLeaveRequest("r1");
    expect(patch.mock.calls[1]).toEqual([
      "/api/v1/tenant/leave/requests/r1",
      { action: "cancel" },
    ]);
  });
});

describe("leave hooks", () => {
  test("useLeaveHistory caches under its status key and requests that status", async () => {
    const get = spyOnMethod("get", () => Promise.resolve({ rows: [], total: 0 }));
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    const { result } = renderHook(() => useLeaveHistory("APPROVED"), { wrapper: makeWrapper(qc) });
    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(qc.getQueryData(leaveKeys.allRequests("APPROVED"))).toEqual({ rows: [], total: 0 });
    expect(String(get.mock.calls[0][0])).toContain("status=APPROVED");
  });

  test("useReviewLeaveRequest patches the request and invalidates the leave root", async () => {
    const patch = spyOnMethod("patch", () => Promise.resolve({ pendingApproval: false }));
    const qc = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
    const invalidate = spyOn(qc, "invalidateQueries");
    const { result } = renderHook(() => useReviewLeaveRequest(), { wrapper: makeWrapper(qc) });
    await act(async () => {
      await result.current.mutateAsync({ id: "r1", action: "approve" });
    });
    expect(patch).toHaveBeenCalledWith("/api/v1/tenant/leave/requests/r1", {
      action: "approve",
      note: undefined,
    });
    expect(invalidate).toHaveBeenCalledWith({ queryKey: leaveKeys.all });
  });
});
