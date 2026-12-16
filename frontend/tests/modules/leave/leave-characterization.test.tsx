import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { leaveColor } from "@/modules/leave/ui/leave-colors";
import { LeaveTypePill, leaveHex } from "@/modules/leave/ui/LeaveTypePill";
import { MyLeaveTab } from "@/modules/leave/ui/MyLeaveRequests";
import LeavePage from "@/modules/leave/ui/LeavePage";
import { LeaveApprovalsTab } from "@/modules/leave/ui/LeaveApprovals";
import { ApplyLeaveDialog } from "@/modules/leave/ui/ApplyLeaveDialog";
import { TypeDialog } from "@/modules/leave/ui/LeaveTypeDialog";
import { LeaveCalendarTab } from "@/modules/leave/ui/LeaveCalendar";
import { LeaveTypesTab } from "@/modules/leave/ui/LeaveTypes";
import { LeaveBlackoutsSection } from "@/modules/leave/ui/LeaveBlackouts";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";

// Task F (Leave) characterization — P14 audit-and-fix. Happy-dom cannot
// compute contrast; M3/M4 ratios are recorded in the task report. HEX text
// shades below are the one-step-darker Tailwind shades (see report).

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

const balanceRow = {
  leaveTypeId: "t1",
  leaveTypeName: "Annual",
  colorKey: "emerald",
  year: 2026,
  entitled: 20,
  used: 8,
  pending: 0,
  carriedForward: 0,
  available: 12,
};

const approvedRequest = {
  id: "r1",
  employeeId: "e1",
  employeeName: "Ada Lovelace",
  employeeCode: "E001",
  leaveTypeId: "t1",
  leaveTypeName: "Annual",
  colorKey: "emerald",
  startDate: "2026-12-01",
  endDate: "2026-12-02",
  days: 2,
  reason: "Family function",
  status: "APPROVED",
  reviewerEmail: "hr@example.com",
  reviewNote: "Enjoy your break",
  reviewedAt: "2026-11-30T10:00:00Z",
  createdAt: "2026-11-29T10:00:00Z",
};

function mockMyLeaveApi() {
  return mockGet((url) => {
    if (url.includes("/leave/balances")) return { rows: [balanceRow], year: 2026 };
    if (url.includes("/leave/requests")) return { rows: [approvedRequest], total: 1 };
    throw new Error(`unexpected GET ${url}`);
  });
}

function setTenantPermissions(permissions: string[]) {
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
        features: { leave: true },
        maintenance: null,
      },
      permissions,
      planModules: ["leave"],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

describe("H1 — balance Progress accessible name", () => {
  test("progressbar is named '<Type> leave used: N%'", async () => {
    mockMyLeaveApi();
    render(<MyLeaveTab />, { wrapper: makeWrapper() });
    const bar = await screen.findByRole("progressbar", { name: /Annual leave used: 40%/ });
    expect(bar.getAttribute("aria-valuenow")).toBe("40");
  });
});

describe("L8 — review-note button target", () => {
  test("review-note button is h-8 w-8 (was h-6 w-6)", async () => {
    mockMyLeaveApi();
    render(<MyLeaveTab />, { wrapper: makeWrapper() });
    const btn = await screen.findByRole("button", { name: "Review note" });
    expect(btn.className).toContain("h-8");
    expect(btn.className).toContain("w-8");
  });
});

describe("M2 — leave:request gate hides Apply (LeavePage wiring)", () => {
  test("session without leave:request sees no Apply button", async () => {
    mockMyLeaveApi();
    setTenantPermissions(["ess:access"]);
    render(<LeavePage />, { wrapper: makeWrapper() });
    // Balance text is the ready signal (independent of the H1 progressbar name).
    await screen.findByText(/days available/);
    expect(screen.queryByRole("button", { name: /Apply for leave/ }) === null).toBe(true);
  });

  test("session with leave:request sees the Apply button", async () => {
    mockMyLeaveApi();
    setTenantPermissions(["leave:request"]);
    render(<LeavePage />, { wrapper: makeWrapper() });
    expect(await screen.findByRole("button", { name: /Apply for leave/ })).not.toBeNull();
  });

  // I-1 (fix round 1): the prop must fail CLOSED — a caller omitting
  // `canRequest` (e.g. a future direct render of MyLeaveTab) must not
  // resurrect the dead-end Apply button. Explicit-true path is pinned
  // end-to-end by the LeavePage test above.
  test("omitting canRequest renders NO Apply button (fail-closed default)", async () => {
    mockMyLeaveApi();
    render(<MyLeaveTab />, { wrapper: makeWrapper() });
    await screen.findByText(/days available/);
    expect(screen.queryByRole("button", { name: /Apply for leave/ }) === null).toBe(true);
  });
});

describe("M1 — pending-queue error branch (never 'Queue is clear' on failure)", () => {
  test("pending query rejects -> InlineErrorMessage + retry, no empty-state claim", async () => {
    silenceConsoleError();
    mockGet((url) => {
      if (url.includes("status=PENDING")) throw new Error("Pending boom");
      return { rows: [], total: 0 };
    });
    render(<LeaveApprovalsTab />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Pending boom")).not.toBeNull();
    expect(screen.getByRole("alert")).not.toBeNull();
    expect(screen.getByRole("button", { name: "Try again" })).not.toBeNull();
    expect(screen.queryByText("Queue is clear") === null).toBe(true);
  });

  test("characterization: empty pending queue still renders 'Queue is clear'", async () => {
    mockGet(() => ({ rows: [], total: 0 }));
    render(<LeaveApprovalsTab />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Queue is clear")).not.toBeNull();
  });
});

describe("M7 — per-row approval checkbox hit area is its row label", () => {
  test("pending row checkbox is wrapped in a <label>", async () => {
    mockGet((url) => {
      if (url.includes("status=PENDING")) return { rows: [approvedRequest], total: 1 };
      return { rows: [], total: 0 };
    });
    render(<LeaveApprovalsTab />, { wrapper: makeWrapper() });
    const box = await screen.findByRole("checkbox", { name: /Select Ada Lovelace's leave request/ });
    expect(box.closest("label") === null).toBe(false);
    expect(box.className).toContain("focus-visible:outline");
  });
});

describe("M6 — Apply-dialog leave-type select states", () => {
  test("types query rejects -> error notice under the select, not a silent empty select", async () => {
    silenceConsoleError();
    mockGet((url) => {
      if (url.includes("/leave/types")) throw new Error("Types boom");
      if (url.includes("/tenant/settings")) return { organization: { weeklyOffDays: [0] } };
      return { rows: [] };
    });
    render(<ApplyLeaveDialog open onOpenChange={() => {}} onApplied={() => {}} />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Types boom")).not.toBeNull();
    expect(screen.getByRole("alert")).not.toBeNull();
  });

  test("types query pending -> loading text under the select", async () => {
    mockGet((url) => {
      if (url.includes("/leave/types")) return new Promise(() => {});
      if (url.includes("/tenant/settings")) return { organization: { weeklyOffDays: [0] } };
      return { rows: [] };
    });
    render(<ApplyLeaveDialog open onOpenChange={() => {}} onApplied={() => {}} />, { wrapper: makeWrapper() });
    expect(await screen.findByText(/Loading leave types/)).not.toBeNull();
  });
});

describe("M5 + L3 — TypeDialog switches named, swatches expose pressed state", () => {
  async function renderDialog() {
    mockGet((url) => {
      if (url.includes("/organization")) return { departments: [], designations: [], locations: [] };
      return { rows: [] };
    });
    return render(<TypeDialog open onOpenChange={() => {}} type={null} loading={false} onSave={() => {}} />, {
      wrapper: makeWrapper(),
    });
  }

  test("every Switch carries an explicit accessible name (aria-label)", async () => {
    await renderDialog();
    for (const name of [
      "Paid leave",
      "Approval required",
      "Carry forward",
      "Probationers eligible",
      "Encashment eligible",
      "Allow negative balance",
    ]) {
      const sw = screen.getByRole("switch", { name });
      expect(sw.getAttribute("aria-label")).toBe(name);
    }
  });

  test("selected color swatch has aria-pressed=true, others false", async () => {
    await renderDialog();
    const emerald = await screen.findByRole("button", { name: "Color emerald" });
    expect(emerald.getAttribute("aria-pressed")).toBe("true");
    expect(screen.getByRole("button", { name: "Color amber" }).getAttribute("aria-pressed")).toBe("false");
  });
});

describe("M3 + L5 — calendar chips: darker shade bg + sr-only employee/type text", () => {
  function currentMonthDay() {
    const now = new Date();
    const m = `${now.getMonth() + 1}`.padStart(2, "0");
    return `${now.getFullYear()}-${m}-15`;
  }

  test("chip uses the emerald text shade (#047857) as background and carries sr-only name/type", async () => {
    mockGet((url) => {
      if (url.includes("/leave/calendar"))
        return {
          month: currentMonthDay().slice(0, 7),
          days: [
            {
              date: currentMonthDay(),
              holidays: [{ name: "Founders Day" }],
              leaves: [{ employeeName: "Ada Lovelace", leaveTypeName: "Annual", colorKey: "emerald", halfDay: true }],
            },
          ],
        };
      if (url.includes("/tenant/settings")) return { organization: { weeklyOffDays: [0] } };
      return { rows: [] };
    });
    const { container } = render(<LeaveCalendarTab />, { wrapper: makeWrapper() });
    const sr = await screen.findByText(/Ada Lovelace — Annual \(half day\)/);
    expect(sr.className).toContain("sr-only");
    const chip = sr.closest("[title]") as HTMLElement;
    expect(["#047857", "rgb(4, 120, 87)"]).toContain(chip.style.backgroundColor);
    expect(container.textContent).toContain("Founders Day");
  });

  test("L2: calendar error renders InlineErrorMessage (role=alert) with retry", async () => {
    silenceConsoleError();
    mockGet((url) => {
      if (url.includes("/leave/calendar")) throw new Error("Calendar boom");
      if (url.includes("/tenant/settings")) return { organization: { weeklyOffDays: [0] } };
      return { rows: [] };
    });
    render(<LeaveCalendarTab />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Calendar boom")).not.toBeNull();
    expect(screen.getByRole("alert")).not.toBeNull();
    expect(screen.getByRole("button", { name: "Try again" })).not.toBeNull();
    expect(screen.queryByText(/Loading calendar/) === null).toBe(true);
  });

  test("L2: calendar loading shows skeleton placeholders, not bare loading text", async () => {
    mockGet((url) => {
      if (url.includes("/leave/calendar")) return new Promise(() => {});
      if (url.includes("/tenant/settings")) return { organization: { weeklyOffDays: [0] } };
      return { rows: [] };
    });
    const { container } = render(<LeaveCalendarTab />, { wrapper: makeWrapper() });
    await waitFor(() => expect(screen.getByText(/team calendar|Approved leaves only/i)).not.toBeNull());
    expect(container.querySelector('[data-slot="skeleton"]')).not.toBeNull();
  });
});

describe("M4 + L1 — pill text shade + single hex source", () => {
  test("pill name renders in the emerald text shade; identity hex unchanged for dot/border", () => {
    const { container } = render(<LeaveTypePill name="Annual" colorKey="emerald" />);
    const pill = container.querySelector("[title='Annual']") as HTMLElement;
    expect(["#047857", "rgb(4, 120, 87)"]).toContain(pill.style.color);
    expect(pill.style.backgroundColor).toContain("059669");
    expect(pill.style.borderColor).toContain("059669");
  });

  test("leaveHex === leaveColor for every key (single source, incl. cross-module consumers)", () => {
    for (const key of ["emerald", "teal", "rose", "zinc", "amber", "unknown", null]) {
      expect(leaveHex(key)).toBe(leaveColor(key));
    }
  });
});

describe("L4 — BoolMark sr-only Yes/No", () => {
  test("Paid/Approval/Carry-forward cells expose sr-only Yes/No text", async () => {
    const typeRow = {
      ...approvedRequest,
      id: "t1",
      name: "Annual",
      code: "AL",
      annualQuota: 20,
      isPaid: true,
      requiresApproval: false,
      carryForward: true,
      colorKey: "emerald",
      description: null,
    };
    mockGet((url) => {
      if (url.includes("/leave/blackouts")) return [];
      if (url.includes("/leave/types")) return { rows: [typeRow], total: 1 };
      return { rows: [] };
    });
    const { container } = render(<LeaveTypesTab />, { wrapper: makeWrapper() });
    await waitFor(() => expect(screen.getByText("Annual")).not.toBeNull());
    const srTexts = [...container.querySelectorAll(".sr-only")].map((el) => el.textContent);
    expect(srTexts).toContain("Yes");
    expect(srTexts).toContain("No");
  });
});

describe("L6 — blackouts type-select unavailable notice", () => {
  test("types query rejects -> notice under the select that blackouts apply to all types", async () => {
    mockGet((url) => {
      if (url.includes("/leave/blackouts")) return [];
      if (url.includes("/leave/types")) throw new Error("Types boom");
      return { rows: [] };
    });
    render(<LeaveBlackoutsSection />, { wrapper: makeWrapper() });
    expect(await screen.findByText(/Leave types unavailable/)).not.toBeNull();
  });
});
