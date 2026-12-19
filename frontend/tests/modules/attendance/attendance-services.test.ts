import { createElement, type ReactNode } from "react";
import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { act, renderHook, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

import { api } from "@/shared/middleware/client-api.client";
import { attendanceKeys, attendanceSharedKeys } from "@/modules/attendance/services/att-keys";
import * as attApi from "@/modules/attendance/services/att-api";
import * as bioApi from "@/modules/attendance/services/att-biometric-api";
import { useCorrections, useReviewCorrection, useSaveHoliday } from "@/modules/attendance/services/att-queries";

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

describe("attendance query-key factory", () => {
  test("every module key sits under the single att root", () => {
    const keys = [
      attendanceKeys.recordsRoot(),
      attendanceKeys.records({ from: "2026-12-01", to: "2026-12-07", status: "ALL", scope: "self", page: 1 }),
      attendanceKeys.today("2026-12-17", 2),
      attendanceKeys.todaySummary("2026-12-17"),
      attendanceKeys.me("2026-12"),
      attendanceKeys.ownRecent(),
      attendanceKeys.corrections("ALL", 1),
      attendanceKeys.holidaysRoot(),
      attendanceKeys.holidays("2026"),
      attendanceKeys.shifts(),
      attendanceKeys.shiftAssignmentsRoot(),
      attendanceKeys.shiftAssignments(3),
      attendanceKeys.shiftSwapsRoot(),
      attendanceKeys.shiftSwaps("PENDING", 1),
      attendanceKeys.assignmentDialogOrganization(),
      attendanceKeys.biometricRoot(),
      attendanceKeys.biometricDashboard(),
      attendanceKeys.biometricMappings("d1"),
    ];
    for (const key of keys) expect(key[0]).toBe("att");
    expect(attendanceKeys.records({ from: "a", to: "b", status: "ALL", scope: "self", page: 1 })).toEqual([
      "att", "records", "a", "b", "ALL", "self", 1,
    ]);
    expect(attendanceKeys.shiftAssignments()).toEqual(["att", "shift-assignments"]);
    expect(attendanceKeys.biometricMappings("d1")).toEqual(["att", "biometric", "mappings", "d1"]);
  });

  test("shared settings key matches the settings page key", () => {
    expect(attendanceSharedKeys.tenantSettings()).toEqual(["tenant-settings"]);
  });
});

describe("attendance endpoint URL + body contracts", () => {
  test("records URL omits ALL status and self-scopes without read_all", async () => {
    const get = spyOnMethod("get", () => Promise.resolve({ rows: [], total: 0 }));
    await attApi.fetchAttendanceRecords({
      from: "2026-12-01", to: "2026-12-07", status: "ALL", employeeId: "ALL", readAll: false, page: 1,
    });
    expect(get.mock.calls[0][0]).toBe("/api/v1/tenant/attendance?from=2026-12-01&to=2026-12-07&page=1&pageSize=15");

    await attApi.fetchAttendanceRecords({
      from: "2026-12-01", to: "2026-12-07", status: "PRESENT", employeeId: "e1", readAll: true, page: 2,
    });
    expect(get.mock.calls[1][0]).toBe(
      "/api/v1/tenant/attendance?from=2026-12-01&to=2026-12-07&page=2&pageSize=15&status=PRESENT&employeeId=e1"
    );
  });

  test("today board and summary forward the abort signal", async () => {
    const get = spyOnMethod("get", () => Promise.resolve({ rows: [] }));
    const signal = new AbortController().signal;
    await attApi.fetchTodayBoard("2026-12-17", 2, signal);
    await attApi.fetchTodaySummary("2026-12-17", signal);
    expect(get.mock.calls[0]).toEqual([
      "/api/v1/tenant/attendance?date=2026-12-17&page=2&pageSize=50",
      signal,
    ]);
    expect(get.mock.calls[1]).toEqual([
      "/api/v1/tenant/attendance/summary?from=2026-12-17&to=2026-12-17",
      signal,
    ]);
  });

  test("corrections and swaps build filtered paged URLs", async () => {
    const get = spyOnMethod("get", () => Promise.resolve({ rows: [] }));
    await attApi.fetchCorrections("PENDING", 2);
    await attApi.fetchShiftSwaps("APPROVED", 3);
    expect(get.mock.calls[0][0]).toBe("/api/v1/tenant/attendance/corrections?page=2&pageSize=15&status=PENDING");
    expect(get.mock.calls[1][0]).toBe("/api/v1/tenant/attendance/shift-swaps?page=3&pageSize=15&status=APPROVED");
  });

  test("holiday and shift writes choose POST on create and PATCH on edit", async () => {
    const post = spyOnMethod("post", () => Promise.resolve({}));
    const patch = spyOnMethod("patch", () => Promise.resolve({}));
    const holiday = { name: "Diwali", date: "2026-11-08", type: "PUBLIC" };
    await attApi.saveHoliday(null, holiday);
    expect(post.mock.calls[0]).toEqual(["/api/v1/tenant/attendance/holidays", holiday]);
    await attApi.saveHoliday("h1", holiday);
    expect(patch.mock.calls[0]).toEqual(["/api/v1/tenant/attendance/holidays/h1", holiday]);
    await attApi.saveShift(null, { name: "General" } as never);
    expect(post.mock.calls[1][0]).toBe("/api/v1/tenant/attendance/shifts");
    await attApi.saveShift("s1", { name: "General" } as never);
    expect(patch.mock.calls[1][0]).toBe("/api/v1/tenant/attendance/shifts/s1");
  });

  test("correction review body carries action + note; swap review targets its own path", async () => {
    const patch = spyOnMethod("patch", () => Promise.resolve({}));
    await attApi.reviewCorrection("c1", "approve", "ok");
    expect(patch.mock.calls[0]).toEqual([
      "/api/v1/tenant/attendance/corrections/c1",
      { action: "approve", note: "ok" },
    ]);
    await attApi.reviewShiftSwap("s1", "reject", "busy");
    expect(patch.mock.calls[1]).toEqual([
      "/api/v1/tenant/attendance/shift-swaps/s1",
      { action: "reject", note: "busy" },
    ]);
  });

  test("assignment history forwards the server filters", async () => {
    const get = spyOnMethod("get", () => Promise.resolve({ rows: [] }));
    await attApi.fetchShiftAssignments({
      page: 2,
      sourceType: "EMPLOYEE",
      sourceId: "emp-1",
      shiftId: "s1",
    });
    expect(get.mock.calls[0][0]).toBe(
      "/api/v1/tenant/attendance/shifts/assignments?page=2&pageSize=15&sourceType=EMPLOYEE&sourceId=emp-1&shiftId=s1"
    );
  });

  test("roster board, period locks and correction preview target the depth endpoints", async () => {
    const get = spyOnMethod("get", () => Promise.resolve({}));
    const post = spyOnMethod("post", () => Promise.resolve({}));
    await attApi.fetchShiftRosterBoard("2026-06-15", "2026-06-21");
    await attApi.fetchAttendancePeriodLocks("2026-06-01", "2026-06-30");
    const preview = {
      attendanceId: "rec-1",
      requestedCheckIn: "2026-06-15T03:30:00.000Z",
      requestedCheckOut: "2026-06-15T13:00:00.000Z",
    };
    await attApi.previewCorrection(preview);
    expect(get.mock.calls[0][0]).toBe(
      "/api/v1/tenant/attendance/shifts/assignments/roster?from=2026-06-15&to=2026-06-21"
    );
    expect(get.mock.calls[1][0]).toBe(
      "/api/v1/tenant/attendance/period-locks?from=2026-06-01&to=2026-06-30"
    );
    expect(post.mock.calls[0]).toEqual([
      "/api/v1/tenant/attendance/corrections/preview",
      preview,
    ]);
  });
});

describe("biometric endpoint contracts", () => {
  test("mapping reads encode the device id and token mint switches path on rotate", async () => {
    const get = spyOnMethod("get", () => Promise.resolve([]));
    const post = spyOnMethod("post", () => Promise.resolve({}));
    await bioApi.fetchBiometricMappings("dev/1");
    expect(get.mock.calls[0][0]).toBe("/api/v1/tenant/attendance/biometric/mappings?deviceId=dev%2F1");
    await bioApi.mintConnectorToken("c1", false);
    await bioApi.mintConnectorToken("c1", true);
    expect(post.mock.calls[0][0]).toBe("/api/v1/tenant/attendance/biometric/connectors/c1/mint-token");
    expect(post.mock.calls[1][0]).toBe("/api/v1/tenant/attendance/biometric/connectors/c1/rotate-token");
  });

  test("mapping delete encodes both query params; csv import posts rows", async () => {
    const del = spyOnMethod("del", () => Promise.resolve({}));
    const post = spyOnMethod("post", () => Promise.resolve({ imported: 1, errors: [], mappings: [] }));
    await bioApi.deleteBiometricMapping("d 1", "E/01");
    expect(del.mock.calls[0][0]).toBe(
      "/api/v1/tenant/attendance/biometric/mappings?deviceId=d%201&deviceEmployeeCode=E%2F01"
    );
    const rows = [{ deviceEmployeeCode: "1", employeeCode: "E001", note: null }];
    await bioApi.importBiometricMappings("d1", rows);
    expect(post.mock.calls[0]).toEqual([
      "/api/v1/tenant/attendance/biometric/mappings/import",
      { deviceId: "d1", rows },
    ]);
  });
});

describe("attendance hooks", () => {
  test("useCorrections caches under its status/page key and filters the request", async () => {
    const get = spyOnMethod("get", () => Promise.resolve({ rows: [], total: 0 }));
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    const { result } = renderHook(() => useCorrections("PENDING", 2), { wrapper: makeWrapper(qc) });
    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(qc.getQueryData(attendanceKeys.corrections("PENDING", 2))).toEqual({ rows: [], total: 0 });
    expect(String(get.mock.calls[0][0])).toContain("status=PENDING");
  });

  test("useReviewCorrection patches and invalidates the att root", async () => {
    const patch = spyOnMethod("patch", () => Promise.resolve({ pendingApproval: false }));
    const qc = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
    const invalidate = spyOn(qc, "invalidateQueries");
    const { result } = renderHook(() => useReviewCorrection(), { wrapper: makeWrapper(qc) });
    await act(async () => {
      await result.current.mutateAsync({ id: "c1", action: "approve", note: "ok" });
    });
    expect(patch).toHaveBeenCalledWith("/api/v1/tenant/attendance/corrections/c1", {
      action: "approve",
      note: "ok",
    });
    expect(invalidate).toHaveBeenCalledWith({ queryKey: attendanceKeys.all });
  });

  test("useSaveHoliday invalidates only the holidays family", async () => {
    const post = spyOnMethod("post", () => Promise.resolve({}));
    const qc = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
    const invalidate = spyOn(qc, "invalidateQueries");
    const { result } = renderHook(() => useSaveHoliday(), { wrapper: makeWrapper(qc) });
    await act(async () => {
      await result.current.mutateAsync({
        id: null,
        body: { name: "Holi", date: "2026-03-04", type: "PUBLIC" },
      });
    });
    expect(post).toHaveBeenCalled();
    expect(invalidate).toHaveBeenCalledWith({ queryKey: attendanceKeys.holidaysRoot() });
  });
});
