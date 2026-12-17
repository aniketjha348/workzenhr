import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import * as attApi from "@/modules/attendance/services/att-api";
import { attendanceKeys } from "@/modules/attendance/services/att-keys";
import {
  MyScheduleTab,
  TodayShiftBlock,
  describeScheduleDay,
  fmtShiftDuration,
} from "@/modules/attendance/ui/MySchedule";
import AttendancePage from "@/modules/attendance/ui/AttendancePage";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import type { MyScheduleResponse } from "@/modules/attendance/services/att-api";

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

function setSession(permissions: string[], employeeId: string | null = "e1") {
  const me: MePayload = {
    userType: "tenant",
    platform: null,
    tenant: {
      userType: "tenant",
      user: {
        id: "u1",
        name: "Test User",
        email: "test@example.com",
        role: "EMPLOYEE",
        status: "ACTIVE",
        employeeId,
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
        features: { attendance: true, leave: true },
        maintenance: null,
      },
      permissions,
      planModules: ["attendance"],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

const SCHEDULE: MyScheduleResponse = {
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
    {
      date: "2026-12-18",
      dayOfWeek: "FRIDAY",
      state: "SHIFT",
      shift: {
        id: "s2",
        name: "Night",
        startTime: "22:00",
        endTime: "06:00",
        breakMinutes: 30,
        expectedMinutes: 480,
        shiftType: "OVERNIGHT",
        overnight: true,
        defaultShift: false,
      },
      holidayName: null,
      source: "EMPLOYEE_ASSIGNMENT",
      shiftChanged: true,
    },
    {
      date: "2026-12-19",
      dayOfWeek: "SATURDAY",
      state: "WEEKLY_OFF",
      shift: null,
      holidayName: null,
      source: "EMPLOYEE_ASSIGNMENT",
      shiftChanged: false,
    },
    {
      date: "2026-12-20",
      dayOfWeek: "SUNDAY",
      state: "HOLIDAY",
      shift: null,
      holidayName: "Winter Holiday",
      source: "EMPLOYEE_ASSIGNMENT",
      shiftChanged: false,
    },
    {
      date: "2026-12-21",
      dayOfWeek: "MONDAY",
      state: "UNASSIGNED",
      shift: null,
      holidayName: null,
      source: "FALLBACK_SHIFT",
      shiftChanged: false,
    },
  ],
};

describe("my-schedule service contract (#66)", () => {
  test("URL omits empty params and encodes the window; key is rooted under att", async () => {
    const get = spyOn(api, "get").mockImplementation((async () => SCHEDULE) as never);
    restores.push(() => get.mockRestore());
    await attApi.fetchMySchedule();
    expect(get.mock.calls[0][0]).toBe("/api/v1/tenant/attendance/my-schedule");
    await attApi.fetchMySchedule({ from: "2026-12-17", to: "2026-12-30" });
    expect(get.mock.calls[1][0]).toBe(
      "/api/v1/tenant/attendance/my-schedule?from=2026-12-17&to=2026-12-30"
    );
    expect(attendanceKeys.mySchedule("2026-12-17", "2026-12-30")).toEqual([
      "att", "my-schedule", "2026-12-17", "2026-12-30",
    ]);
    expect(attendanceKeys.mySchedule(null, null)).toEqual(["att", "my-schedule", "today", "default"]);
  });

  test("formatters describe shift duration and each state", () => {
    expect(fmtShiftDuration(540)).toBe("9h");
    expect(fmtShiftDuration(510)).toBe("8h 30m");
    expect(fmtShiftDuration(45)).toBe("45m");
    expect(describeScheduleDay(SCHEDULE.days[0])).toBe("General · 09:00–18:00 · 9h");
    expect(describeScheduleDay(SCHEDULE.days[1])).toContain("(next day)");
    expect(describeScheduleDay(SCHEDULE.days[2])).toBe("Weekly off");
    expect(describeScheduleDay(SCHEDULE.days[3])).toBe("Holiday · Winter Holiday");
    expect(describeScheduleDay(SCHEDULE.days[4])).toBe("Not scheduled");
  });
});

describe("MySchedule UI states (#66)", () => {
  test("schedule tab renders shift, overnight change, weekly off, holiday and unassigned days", async () => {
    mockGet((url) => {
      if (url.includes("/attendance/my-schedule")) return SCHEDULE;
      throw new Error(`unexpected ${url}`);
    });
    render(<MyScheduleTab />, { wrapper: makeWrapper() });
    await waitFor(() => {
      expect(screen.getAllByText(/General · 09:00–18:00/).length).toBeGreaterThan(0);
    });
    expect(screen.getAllByText(/Night · 22:00–06:00 \(next day\)/).length).toBeGreaterThan(0);
    expect(screen.getAllByText("Weekly off").length).toBeGreaterThan(0);
    expect(screen.getAllByText("Holiday · Winter Holiday").length).toBeGreaterThan(0);
    expect(screen.getAllByText("Not scheduled").length).toBeGreaterThan(0);
    expect(screen.getByText("Shift changed")).toBeTruthy();
    expect(screen.getByText("Today")).toBeTruthy();
    expect(screen.getAllByText(/Asia\/Kolkata/).length).toBeGreaterThan(0);
  });

  test("today's shift block shows the resolved shift and fails soft without one", async () => {
    const get = mockGet(() => SCHEDULE);
    const { unmount } = render(<TodayShiftBlock />, { wrapper: makeWrapper() });
    await waitFor(() => expect(screen.getByText("General · 09:00–18:00 · 9h")).toBeTruthy());
    expect(screen.getByText("Today's shift")).toBeTruthy();
    unmount();

    get.mockImplementation((async () => {
      throw new Error("boom");
    }) as never);
    render(<TodayShiftBlock />, { wrapper: makeWrapper() });
    await waitFor(() =>
      expect(screen.getByText("Today's shift isn't available right now.")).toBeTruthy()
    );
  });

  test("today's shift block reports weekly off and unassigned states explicitly", async () => {
    const weeklyOff: MyScheduleResponse = {
      ...SCHEDULE,
      days: [{ ...SCHEDULE.days[2], date: "2026-12-17" }],
    };
    mockGet(() => weeklyOff);
    const { unmount } = render(<TodayShiftBlock />, { wrapper: makeWrapper() });
    await waitFor(() => expect(screen.getByText("Weekly off")).toBeTruthy());
    unmount();

    const unassigned: MyScheduleResponse = {
      ...SCHEDULE,
      days: [{ ...SCHEDULE.days[4], date: "2026-12-17" }],
    };
    mockGet(() => unassigned);
    render(<TodayShiftBlock />, { wrapper: makeWrapper() });
    await waitFor(() => expect(screen.getByText("Not scheduled")).toBeTruthy());
  });

  test("employees without manage_shifts get My schedule but not the Shifts admin tab", async () => {
    window.history.replaceState(null, "", "/app/attendance?tab=my-schedule");
    setSession(["attendance:read_own", "ess:access"]);
    mockGet((url) => {
      if (url.includes("/attendance/my-schedule")) return SCHEDULE;
      throw new Error(`unexpected ${url}`);
    });
    render(<AttendancePage />, { wrapper: makeWrapper() });
    expect(screen.getByRole("tab", { name: "My schedule" })).toBeTruthy();
    expect(screen.queryByRole("tab", { name: "Shifts" })).toBeNull();
    expect(screen.queryByRole("tab", { name: "Holidays" })).toBeNull();
    await waitFor(() =>
      expect(screen.getAllByText(/General · 09:00–18:00/).length).toBeGreaterThan(0)
    );
  });

  test("managers keep the permission-gated Shifts admin tab alongside My schedule", () => {
    window.history.replaceState(null, "", "/app/attendance?tab=my-schedule");
    setSession(["attendance:manage_shifts", "attendance:manage_holidays"]);
    mockGet((url) => {
      if (url.includes("/attendance/my-schedule")) return SCHEDULE;
      throw new Error(`unexpected ${url}`);
    });
    render(<AttendancePage />, { wrapper: makeWrapper() });
    expect(screen.getByRole("tab", { name: "My schedule" })).toBeTruthy();
    expect(screen.getByRole("tab", { name: "Shifts" })).toBeTruthy();
    expect(screen.getByRole("tab", { name: "Holidays" })).toBeTruthy();
  });

  test("users without a linked employee profile do not see the My schedule tab", () => {
    window.history.replaceState(null, "", "/app/attendance?tab=me");
    setSession(["attendance:read_own"], null);
    mockGet((url) => {
      if (url.includes("/attendance/me")) {
        return { records: [], summary: { present: 0, absent: 0, late: 0, halfDay: 0, onLeave: 0, holiday: 0, workedMinutes: 0, overtimeMinutes: 0 } };
      }
      throw new Error(`unexpected ${url}`);
    });
    render(<AttendancePage />, { wrapper: makeWrapper() });
    expect(screen.queryByRole("tab", { name: "My schedule" })).toBeNull();
    expect(screen.queryByRole("tab", { name: "Shifts" })).toBeNull();
  });

  test("tab switching shows the schedule view", async () => {
    window.history.replaceState(null, "", "/app/attendance?tab=me");
    setSession(["attendance:read_own"]);
    mockGet((url) => {
      if (url.includes("/attendance/my-schedule")) return SCHEDULE;
      if (url.includes("/attendance/me")) {
        return { records: [], summary: { present: 0, absent: 0, late: 0, halfDay: 0, onLeave: 0, holiday: 0, workedMinutes: 0, overtimeMinutes: 0 } };
      }
      throw new Error(`unexpected ${url}`);
    });
    render(<AttendancePage />, { wrapper: makeWrapper() });
    fireEvent.click(screen.getByRole("tab", { name: "My schedule" }));
    await waitFor(() =>
      expect(screen.getAllByText(/General · 09:00–18:00/).length).toBeGreaterThan(0)
    );
  });
});
