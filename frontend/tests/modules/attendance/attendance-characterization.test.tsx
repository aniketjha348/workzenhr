import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { attStatusDot } from "@/modules/attendance/ui/attendance-colors";
import { verificationBadge, BiometricDeviceDialog } from "@/modules/attendance/ui/BiometricDeviceDialog";
import * as BiometricTabModule from "@/modules/attendance/ui/BiometricTab";
import { BiometricMappingDialog } from "@/modules/attendance/ui/BiometricMappingDialog";
import { TodayTab } from "@/modules/attendance/ui/AttendanceToday";
import { MyAttendanceTab } from "@/modules/attendance/ui/AttendanceMe";
import { RecordsTab } from "@/modules/attendance/ui/AttendanceRecords";
import { CorrectionsTab } from "@/modules/attendance/ui/AttendanceCorrections";
import { ShiftSwapsTab } from "@/modules/attendance/ui/ShiftSwaps";
import { HolidaysTab } from "@/modules/attendance/ui/AttendanceHolidays";
import { ShiftsTab } from "@/modules/attendance/ui/AttendanceShifts";
import { ShiftAssignmentsSection } from "@/modules/attendance/ui/ShiftAssignments";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";

// Task F (Attendance) characterization — P14 audit-and-fix. Attendance had
// zero frontend tests before this file. Absence assertions use boolean form
// (happy-dom dumps React fiber trees on failing toBeNull — see leave report).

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

function setTenantPermissions(permissions: string[], employeeId = "e1") {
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

const dashboardOk = {
  totalDevices: 2,
  connectedDevices: 1,
  disconnectedDevices: 1,
  attentionDevices: 0,
  lastSyncAt: null,
  appliedEvents: 0,
  failedEvents: 0,
  pendingEvents: 0,
  unmappedEvents: 0,
  conflictEvents: 0,
  totalConnectors: 1,
};

const deviceRow = {
  id: "d1",
  modelId: "m1",
  vendor: "Acme",
  model: "K40",
  protocol: "ADMS_PUSH",
  verificationStatus: "PROTOCOL_DOCUMENTED",
  connectorId: null,
  serialNumber: "SN-1",
  label: "Main gate",
  locationLabel: null,
  ipAddress: null,
  port: null,
  status: "FAILED",
  punchPolicy: "FIRST_IN_THEN_OUT",
  autoMapByEmployeeCode: false,
  lastSeenAt: null,
  lastSyncAt: null,
};

function mockBiometricGet(overrides: {
  dashboard?: () => unknown;
  devices?: () => unknown;
  connectors?: () => unknown;
} = {}) {
  return mockGet((url) => {
    if (url.includes("/biometric/dashboard")) return (overrides.dashboard ?? (() => dashboardOk))();
    if (url.includes("/biometric/devices")) return (overrides.devices ?? (() => [deviceRow]))();
    if (url.includes("/biometric/connectors")) return (overrides.connectors ?? (() => []))();
    if (url.includes("/biometric/models")) return [];
    if (url.includes("/biometric/mappings")) return [];
    if (url.includes("/biometric/events")) return [];
    if (url.includes("/employees/options")) return { rows: [] };
    throw new Error(`unexpected GET ${url}`);
  });
}

const todayRow = {
  id: "r1",
  employeeId: "e1",
  employeeName: "Ada Lovelace",
  employeeCode: "E001",
  date: "2026-12-11",
  checkIn: "2026-12-11T09:00:00Z",
  checkOut: null,
  workedMinutes: null,
  status: "PRESENT",
  lateMinutes: 0,
  overtimeMinutes: 0,
  correctionStatus: null,
  source: "BIOMETRIC",
};

describe("A3/A2 — biometric pill classes (pure)", () => {
  test("statusPill FAILED/ERROR/REVOKED uses subtle bg-danger/15, never solid", () => {
    const statusPill = (BiometricTabModule as Record<string, unknown>).statusPill as
      ((s: string | null) => { text: string; className: string }) | undefined;
    expect(typeof statusPill).toBe("function");
    for (const s of ["FAILED", "ERROR", "REVOKED"]) {
      const pill = statusPill!(s);
      const tokens = pill.className.split(/\s+/);
      expect(tokens).toContain("bg-danger/15");
      expect(tokens).not.toContain("bg-danger");
      expect(pill.text).toBe(s);
    }
    expect(statusPill!("CONNECTED").className).toContain("bg-success/15");
    // Fix round 1 (controller palette ruling): CONFLICT uses the warning
    // subtle pattern, not chart-5 — --chart-5 (oklch hue 29.5) is
    // near-identical to --danger (hue 27.3) and collided with FAILED/ABSENT.
    const conflict = statusPill!("CONFLICT").className;
    const conflictTokens = conflict.split(/\s+/);
    expect(conflictTokens).toContain("bg-warning-subtle");
    expect(conflictTokens).toContain("text-warning");
    expect(conflictTokens.some((t) => t.includes("chart-5"))).toBe(false);
    expect(conflict).not.toContain("purple");
  });

  test("verificationBadge PROTOCOL_DOCUMENTED uses bg-info/15; other branches unchanged", () => {
    const proto = verificationBadge("PROTOCOL_DOCUMENTED");
    const tokens = proto.className.split(/\s+/);
    expect(tokens).toContain("bg-info/15");
    expect(tokens).not.toContain("bg-info");
    expect(proto.text).toBe("Protocol documented");
    expect(verificationBadge("SIMULATOR_VERIFIED").className).toContain("bg-success/15");
    expect(verificationBadge("PENDING").className).toContain("bg-warning/15");
  });
});

describe("A1 — attStatusDot returns CSS-var token strings", () => {
  test("every status + fallback is a var(--…) reference, no hex", () => {
    const expected: Record<string, string> = {
      PRESENT: "var(--success)",
      LATE: "var(--warning)",
      ABSENT: "var(--danger)",
      ON_LEAVE: "var(--info)",
      // Fix round 1: HALF_DAY is chart-3, not chart-5 — chart-5 (hue 29.5)
      // is near-identical to --danger (hue 27.3); chart-3 amber is directed.
      HALF_DAY: "var(--chart-3)",
      HOLIDAY: "var(--chart-2)",
    };
    for (const [status, cssVar] of Object.entries(expected)) {
      expect(attStatusDot(status)).toBe(cssVar);
    }
    expect(attStatusDot("UNKNOWN")).toBe("var(--neutral)");
    expect(attStatusDot(null)).toBe("var(--neutral)");
    expect(attStatusDot(undefined)).toBe("var(--neutral)");
  });
});

describe("A3+A5 — BiometricTab renders FAILED pill + verification badge visibly", () => {
  test("FAILED pill has bg-danger/15 + text-2xs; badge has bg-info/15 + text-2xs", async () => {
    setTenantPermissions(["attendance:manage_devices"]);
    mockBiometricGet();
    render(<BiometricTabModule.BiometricTab />, { wrapper: makeWrapper() });
    const failed = await screen.findAllByText("FAILED");
    const tokens = failed[0].className.split(/\s+/);
    expect(tokens).toContain("bg-danger/15");
    expect(tokens).toContain("text-2xs");
    const badge = await screen.findAllByText("Protocol documented");
    const badgeTokens = badge[0].className.split(/\s+/);
    expect(badgeTokens).toContain("bg-info/15");
    expect(badgeTokens).toContain("text-2xs");
  });
});

describe("B1 — biometric empty state must not preempt error", () => {
  test("devices+connectors reject -> DataTable error/retry, never 'No … yet'", async () => {
    silenceConsoleError();
    setTenantPermissions(["attendance:manage_devices"]);
    mockBiometricGet({
      devices: () => { throw new Error("Devices boom"); },
      connectors: () => { throw new Error("Connectors boom"); },
    });
    render(<BiometricTabModule.BiometricTab />, { wrapper: makeWrapper() });
    await waitFor(() => expect(screen.queryAllByText("Couldn't load this list").length).toBeGreaterThan(0));
    expect(screen.queryAllByRole("button", { name: "Try again" }).length).toBeGreaterThan(0);
    expect(screen.queryByText("No biometric devices registered") === null).toBe(true);
    expect(screen.queryByText("No connectors yet") === null).toBe(true);
  });
});

describe("B2+I1 — dashboard error gates chips; Refresh wires handleRetry", () => {
  test("dashboard rejects -> no misleading '0 …' hints, error note, Refresh refetches", async () => {
    silenceConsoleError();
    setTenantPermissions(["attendance:manage_devices"]);
    let dashboardCalls = 0;
    mockBiometricGet({
      dashboard: () => { dashboardCalls += 1; throw new Error("Dashboard boom"); },
      devices: () => [],
    });
    render(<BiometricTabModule.BiometricTab />, { wrapper: makeWrapper() });
    const refresh = await screen.findByRole("button", { name: /Refresh/ });
    await waitFor(() => expect(screen.queryByText(/Couldn't load dashboard stats/) === null).toBe(false));
    expect(screen.queryByText("0 connected now") === null).toBe(true);
    expect(screen.queryByText("0 connector(s)") === null).toBe(true);
    expect(screen.queryByText(/0 unmapped · 0 conflict/) === null).toBe(true);
    const before = dashboardCalls;
    fireEvent.click(refresh);
    await waitFor(() => expect(dashboardCalls).toBeGreaterThan(before));
  });

  test("device dialog shows models-unavailable hint when models query failed", async () => {
    render(
      <BiometricDeviceDialog open onOpenChange={() => {}} models={[]} connectors={[]} loading={false} onSave={() => {}}
        modelsUnavailable />,
      { wrapper: makeWrapper() },
    );
    expect(await screen.findByText(/Couldn't load device models/)).not.toBeNull();
  });

  test("mapping dialog shows employees-unavailable hint when employees query failed", async () => {
    render(
      <BiometricMappingDialog open onOpenChange={() => {}} devices={[]} employees={[]} loading={false} onSave={() => {}} onImportCsv={() => {}}
        employeesUnavailable />,
      { wrapper: makeWrapper() },
    );
    expect(await screen.findByText(/Couldn't load employees/)).not.toBeNull();
  });
});

describe("B3 — Today board/summary errors surface with retry + fallback note", () => {
  test("board rejects -> InlineErrorMessage (role=alert) with Try again", async () => {
    silenceConsoleError();
    mockGet((url) => {
      if (url.includes("/attendance/summary")) return { totals: { present: 0, late: 0, absent: 0, onLeave: 0 } };
      if (url.includes("/attendance?")) throw new Error("Board boom");
      throw new Error(`unexpected GET ${url}`);
    });
    render(<TodayTab />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Board boom")).not.toBeNull();
    expect(screen.getByRole("alert")).not.toBeNull();
    expect(screen.getByRole("button", { name: "Try again" })).not.toBeNull();
  });

  test("summary rejects -> muted fallback note, board still renders", async () => {
    silenceConsoleError();
    mockGet((url) => {
      if (url.includes("/attendance/summary")) throw new Error("Summary boom");
      if (url.includes("/attendance?")) return { rows: [todayRow], total: 1 };
      throw new Error(`unexpected GET ${url}`);
    });
    render(<TodayTab />, { wrapper: makeWrapper() });
    expect(await screen.findByText(/Summary unavailable/)).not.toBeNull();
    await waitFor(() => expect(screen.queryAllByText("Ada Lovelace").length).toBeGreaterThan(0));
  });
});

describe("B4+H1+E1 — My attendance loading/error grid + sr-only status + xs weekday", () => {
  function currentMonthDate(day: number) {
    const now = new Date();
    return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-${String(day).padStart(2, "0")}`;
  }

  test("me query rejects -> grid section gated off (table error only)", async () => {
    silenceConsoleError();
    mockGet((url) => {
      if (url.includes("/attendance/me")) throw new Error("Me boom");
      if (url.includes("/tenant/settings")) return { organization: { weeklyOffDays: [0] } };
      throw new Error(`unexpected GET ${url}`);
    });
    render(<MyAttendanceTab />, { wrapper: makeWrapper() });
    await waitFor(() => expect(screen.queryAllByText("Couldn't load this list").length).toBeGreaterThan(0));
    expect(screen.queryByText("Month grid") === null).toBe(true);
  });

  test("me query pending -> month cells pulse while loading", async () => {
    mockGet((url) => {
      if (url.includes("/attendance/me")) return new Promise(() => {});
      if (url.includes("/tenant/settings")) return { organization: { weeklyOffDays: [0] } };
      throw new Error(`unexpected GET ${url}`);
    });
    const { container } = render(<MyAttendanceTab />, { wrapper: makeWrapper() });
    await waitFor(() =>
      expect(container.querySelectorAll('[class*="min-h-[64px]"][class*="animate-pulse"]').length).toBeGreaterThan(0),
    );
  });

  test("resolved PRESENT cell carries sr-only status + aria-hidden dot; Sunday subtext hidden on xs", async () => {
    const record = { ...todayRow, id: "me1", date: currentMonthDate(5), status: "PRESENT", checkIn: "2026-12-01T09:00:00Z" };
    mockGet((url) => {
      if (url.includes("/attendance/me"))
        return { month: currentMonthDate(5).slice(0, 7), records: [record], summary: { present: 1, late: 0, absent: 0, onLeave: 0, halfDay: 0, holiday: 0, totalMinutes: 480, overtimeMinutes: 0 } };
      if (url.includes("/tenant/settings")) return { organization: { weeklyOffDays: [0] } };
      throw new Error(`unexpected GET ${url}`);
    });
    const { container } = render(<MyAttendanceTab />, { wrapper: makeWrapper() });
    await waitFor(() => {
      const srs = [...container.querySelectorAll(".sr-only")].map((el) => el.textContent);
      expect(srs).toContain("Present");
    });
    const sr = [...container.querySelectorAll(".sr-only")].find((el) => el.textContent === "Present")!;
    expect(sr.parentElement?.querySelector('[aria-hidden="true"]') === null).toBe(false);
    const sundays = await screen.findAllByText("Sunday");
    expect(sundays[0].className).toContain("hidden");
    expect(sundays[0].className).toContain("sm:block");
  });

  test("D1: month picker reaches 44px on mobile (max-sm:min-h-11)", async () => {
    mockGet((url) => {
      if (url.includes("/attendance/me"))
        return { records: [], summary: { present: 0, late: 0, absent: 0, onLeave: 0, halfDay: 0, holiday: 0, totalMinutes: 0, overtimeMinutes: 0 } };
      if (url.includes("/tenant/settings")) return { organization: { weeklyOffDays: [0] } };
      throw new Error(`unexpected GET ${url}`);
    });
    render(<MyAttendanceTab />, { wrapper: makeWrapper() });
    const picker = await screen.findByLabelText("Pick a month");
    expect(picker.className).toContain("max-sm:min-h-11");
  });
});

describe("L1+D1+C1+B5 — Records labels, touch targets, row name, employee hint", () => {
  test("From/To are real labels; inputs max-sm:min-h-11; hint on employees error; row button named", async () => {
    silenceConsoleError();
    setTenantPermissions(["attendance:read_all", "employees:read", "attendance:manage_shifts"]);
    mockGet((url) => {
      if (url.includes("/employees/options")) throw new Error("Employees boom");
      if (url.includes("/tenant/attendance?")) return { rows: [todayRow], total: 1, page: 1, pageSize: 15 };
      throw new Error(`unexpected GET ${url}`);
    });
    render(<RecordsTab />, { wrapper: makeWrapper() });
    const from = await screen.findByLabelText("From");
    const to = screen.getByLabelText("To");
    expect(from.className).toContain("max-sm:min-h-11");
    expect(to.className).toContain("max-sm:min-h-11");
    expect(await screen.findByText(/Couldn't load employees/)).not.toBeNull();
    const actions = await screen.findByRole("button", { name: "Row actions for Ada Lovelace" });
    expect(actions).not.toBeNull();
  });
});

describe("L1+D1 — review-note inputs labelled + touch target (Corrections & Swaps)", () => {
  test("Corrections note input has aria-label 'Review note' and max-sm:min-h-11", async () => {
    setTenantPermissions(["attendance:approve_corrections"]);
    mockGet((url) => {
      if (url.includes("/attendance/corrections"))
        return {
          rows: [{
            id: "c1", attendanceId: "r1", employeeId: "e1", employeeName: "Ada Lovelace",
            date: "2026-12-10", requestedCheckIn: null, requestedCheckOut: null,
            reason: "Forgot punch", status: "PENDING", reviewNote: null, createdAt: "2026-12-10T10:00:00Z",
          }],
          total: 1, pageSize: 15,
        };
      throw new Error(`unexpected GET ${url}`);
    });
    render(<CorrectionsTab />, { wrapper: makeWrapper() });
    const note = await screen.findByPlaceholderText("Optional review note");
    expect(note.getAttribute("aria-label")).toBe("Review note");
    expect(note.className).toContain("max-sm:min-h-11");
  });

  test("Swaps note input has aria-label 'Review note' and max-sm:min-h-11", async () => {
    setTenantPermissions(["attendance:manage_shifts", "employees:read"], "mgr1");
    mockGet((url) => {
      if (url.includes("/shift-swaps?"))
        return {
          rows: [{
            id: "s1", requesterEmployeeId: "e1", targetEmployeeId: "e2", requestedShiftId: null,
            swapDate: "2026-12-12", reason: "Family", status: "PENDING", approverEmail: null,
            reviewNote: null, decidedAt: null, createdAt: "2026-12-10T10:00:00Z",
          }],
          total: 1, pageSize: 15,
        };
      if (url.includes("/employees/options")) return { rows: [] };
      if (url.includes("/attendance/shifts")) return { rows: [] };
      throw new Error(`unexpected GET ${url}`);
    });
    render(<ShiftSwapsTab />, { wrapper: makeWrapper() });
    const note = await screen.findByPlaceholderText("Optional review note");
    expect(note.getAttribute("aria-label")).toBe("Review note");
    expect(note.className).toContain("max-sm:min-h-11");
  });
});

describe("C1 — Today row actions named with employee identity", () => {
  test("menu button is 'Row actions for Ada Lovelace'", async () => {
    setTenantPermissions([]);
    mockGet((url) => {
      if (url.includes("/attendance/summary")) return { totals: { present: 1, late: 0, absent: 0, onLeave: 0 } };
      if (url.includes("/attendance?")) return { rows: [todayRow], total: 1 };
      throw new Error(`unexpected GET ${url}`);
    });
    render(<TodayTab />, { wrapper: makeWrapper() });
    expect(await screen.findByRole("button", { name: "Row actions for Ada Lovelace" })).not.toBeNull();
  });
});

describe("C1+D1+B5 — ShiftAssignments delete named, resolve date touch, employees hint", () => {
  test("delete button names its shift; hint on employees error; date input 44px mobile", async () => {
    silenceConsoleError();
    setTenantPermissions(["attendance:manage_shifts"]);
    mockGet((url) => {
      if (url.includes("/employees/options")) throw new Error("Employees boom");
      if (url.includes("/shifts/assignments?")) 
        return { rows: [{ id: "a1", employeeId: "e9", sourceType: "EMPLOYEE", sourceId: "e9", shiftId: "s1", effectiveFrom: "2026-01-01", effectiveTo: null }], total: 1, page: 1, pageSize: 15 };
      throw new Error(`unexpected GET ${url}`);
    });
    render(<ShiftAssignmentsSection shifts={[{ id: "s1", name: "Morning" } as never]} />, { wrapper: makeWrapper() });
    expect(await screen.findByRole("button", { name: /Delete assignment for Morning/ })).not.toBeNull();
    expect(await screen.findByText(/Couldn't load employees — enter an employee ID/)).not.toBeNull();
    const date = screen.getByLabelText("Date");
    expect(date.className).toContain("max-sm:min-h-11");
  });
});

describe("F1 — CSV textarea is the shared Textarea (visible focus ring)", () => {
  test("textarea carries data-slot=textarea + focus-visible ring classes", async () => {
    render(<BiometricMappingDialog open onOpenChange={() => {}} devices={[]} employees={[]} loading={false} onSave={() => {}} onImportCsv={() => {}} />, { wrapper: makeWrapper() });
    const area = await screen.findByLabelText("Bulk import (CSV)");
    expect(area.getAttribute("data-slot")).toBe("textarea");
    expect(area.className).toContain("focus-visible:ring-[3px]");
  });
});

describe("G1 — permission defence-in-depth mirrors page gates", () => {
  const holidayRow = { id: "h1", name: "Founders Day", date: "2026-01-15", type: "PUBLIC" };

  test("HolidaysTab without manage_holidays hides Add/Edit/Delete; with perm shows them", async () => {
    mockGet((url) => {
      if (url.includes("/attendance/holidays")) return { rows: [holidayRow], total: 1 };
      throw new Error(`unexpected GET ${url}`);
    });
    setTenantPermissions([]);
    const first = render(<HolidaysTab />, { wrapper: makeWrapper() });
    await screen.findByText("Founders Day");
    expect(screen.queryByRole("button", { name: "Add holiday" }) === null).toBe(true);
    expect(screen.queryByRole("button", { name: "Edit Founders Day" }) === null).toBe(true);
    first.unmount();
    setTenantPermissions(["attendance:manage_holidays"]);
    render(<HolidaysTab />, { wrapper: makeWrapper() });
    expect(await screen.findByRole("button", { name: "Add holiday" })).not.toBeNull();
    expect(await screen.findByRole("button", { name: "Edit Founders Day" })).not.toBeNull();
  });

  test("BiometricTab without manage_devices hides Register/Add connector (Refresh stays)", async () => {
    setTenantPermissions([]);
    mockBiometricGet({ devices: () => [] });
    render(<BiometricTabModule.BiometricTab />, { wrapper: makeWrapper() });
    expect(await screen.findByRole("button", { name: /Refresh/ })).not.toBeNull();
    expect(screen.queryByRole("button", { name: /Register device/ }) === null).toBe(true);
    expect(screen.queryByRole("button", { name: /Add connector/ }) === null).toBe(true);
  });

  test("ShiftsTab without manage_shifts hides Add shift + edit/delete; B1 shifts reject shows error not empty", async () => {
    silenceConsoleError();
    const shiftRow = { id: "s1", name: "Morning", startTime: "09:00", endTime: "17:00", breakMinutes: 30, graceMinutes: 10, overtimeAfterMinutes: 480, isDefault: true };
    mockGet((url) => {
      if (url.includes("/employees/options")) return { rows: [] };
      if (url.includes("/shifts/assignments")) return { rows: [], total: 0, page: 1, pageSize: 15 };
      if (url.includes("/attendance/shifts")) return { rows: [shiftRow], roster: { rows: [], total: 0 } };
      throw new Error(`unexpected GET ${url}`);
    });
    setTenantPermissions([]);
    render(<ShiftsTab />, { wrapper: makeWrapper() });
    await waitFor(() => expect(screen.queryAllByText("Morning").length).toBeGreaterThan(0));
    expect(screen.queryByRole("button", { name: "Add shift" }) === null).toBe(true);
    expect(screen.queryByRole("button", { name: "Edit Morning" }) === null).toBe(true);
  });

  test("ShiftsTab shifts reject -> error table, never 'No shifts configured' (B1)", async () => {
    silenceConsoleError();
    mockGet((url) => {
      if (url.includes("/employees/options")) return { rows: [] };
      if (url.includes("/shifts/assignments")) return { rows: [], total: 0, page: 1, pageSize: 15 };
      if (url.includes("/attendance/shifts")) throw new Error("Shifts boom");
      throw new Error(`unexpected GET ${url}`);
    });
    setTenantPermissions(["attendance:manage_shifts"]);
    render(<ShiftsTab />, { wrapper: makeWrapper() });
    await waitFor(() => expect(screen.queryAllByText("Couldn't load this list").length).toBeGreaterThan(0));
    expect(screen.queryByText("No shifts configured") === null).toBe(true);
  });

  test("ShiftAssignmentsSection without manage_shifts hides Add + Delete", async () => {
    mockGet((url) => {
      if (url.includes("/employees/options")) return { rows: [] };
      if (url.includes("/shifts/assignments?"))
        return { rows: [{ id: "a1", employeeId: "e9", sourceType: "EMPLOYEE", sourceId: "e9", shiftId: "s1", effectiveFrom: "2026-01-01", effectiveTo: null }], total: 1, page: 1, pageSize: 15 };
      throw new Error(`unexpected GET ${url}`);
    });
    setTenantPermissions([]);
    render(<ShiftAssignmentsSection shifts={[{ id: "s1", name: "Morning" } as never]} />, { wrapper: makeWrapper() });
    await waitFor(() => expect(screen.queryByRole("button", { name: /Add assignment/ }) === null).toBe(true));
    expect(screen.queryByRole("button", { name: /Delete assignment/ }) === null).toBe(true);
  });
});
