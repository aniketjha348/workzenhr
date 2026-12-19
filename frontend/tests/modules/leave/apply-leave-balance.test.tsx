import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { ApplyLeaveDialog } from "@/modules/leave/ui/ApplyLeaveDialog";

// Apply-leave balance awareness: the type select and the day summary show the
// employee's available balance for the chosen type (and flag an over-balance
// range) so a request is not written blind. Server recount stays authoritative.
// The eligibility preview (#110) mirrors the create gates: blocking reasons
// disable submit and are explained inline; warnings and the holiday/sandwich
// context are advisory.

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
});

function makeWrapper() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return function Wrapper({ children }: { children: ReactNode }) {
    return <QueryClientProvider client={qc}>{children}</QueryClientProvider>;
  };
}

const LEAVE_TYPE = {
  id: "lt1",
  name: "Annual Leave",
  colorKey: "blue",
  annualQuota: 12,
};

const BALANCE_BASE = {
  leaveTypeId: "lt1",
  leaveTypeName: "Annual Leave",
  colorKey: "blue",
  year: 2026,
  entitled: 12,
  used: 5,
  pending: 0,
  carriedForward: 0,
  available: 6,
};

const PREVIEW_BASE = {
  leaveTypeId: "lt1",
  employeeId: "emp-1",
  startDate: "2026-01-05",
  endDate: "2026-01-06",
  days: 2,
  baseWorkingDays: 2,
  halfDay: false,
  halfDaySession: null,
  segments: [],
  exceedBalance: "WITHIN",
  blockingReasons: [],
  warnings: [],
  blackouts: [],
  overlapsExistingRequest: false,
  weeklyOffDaysInRange: 0,
  holidayDatesInRange: [],
  sandwichPolicy: "NONE",
  documentRequired: false,
  documentRequiredAfterDays: null,
  documentProvided: false,
  eligibilityRestricted: false,
  eligible: true,
  staffing: { onLeaveCount: 0, names: [] },
};

function mockApi(balances: unknown[], preview: unknown = PREVIEW_BASE) {
  const get = spyOn(api, "get").mockImplementation((async (url: string) => {
    if (url.includes("/leave/types")) return { rows: [LEAVE_TYPE] };
    if (url.includes("/leave/balances")) return { year: 2026, rows: balances };
    if (url.includes("/leave/holidays")) return { rows: [] };
    if (url.includes("/tenant/settings")) return { organization: { weeklyOffDays: [0] } };
    return { rows: [] };
  }) as never);
  const post = spyOn(api, "post").mockImplementation((async (url: string) => {
    if (url.includes("/leave/requests/preview")) return preview;
    return {};
  }) as never);
  restores.push(() => get.mockRestore(), () => post.mockRestore());
  return post;
}

async function pickType() {
  const trigger = await screen.findByRole("combobox", { name: "Leave type" });
  fireEvent.pointerDown(trigger);
  fireEvent.click(trigger);
  const option = await screen.findByRole("option", { name: /Annual Leave/ });
  fireEvent.pointerUp(option);
  fireEvent.click(option);
}

describe("ApplyLeaveDialog — leave balance context", () => {
  test("type option and select hint show the available balance for the chosen type", async () => {
    mockApi([{ ...BALANCE_BASE, pending: 1 }]);
    render(<ApplyLeaveDialog open onOpenChange={() => {}} onApplied={() => {}} />, { wrapper: makeWrapper() });

    const trigger = await screen.findByRole("combobox", { name: "Leave type" });
    fireEvent.pointerDown(trigger);
    fireEvent.click(trigger);
    const option = await screen.findByRole("option", { name: /Annual Leave.*6 available/ });
    fireEvent.pointerUp(option);
    fireEvent.click(option);

    const hint = screen.getByText(/Available balance:/);
    expect(hint.textContent).toContain("6");
    expect(hint.textContent).toContain("of 12 days");
    expect(hint.textContent).toContain("1 pending approval");
  });

  test("a range longer than the available balance shows the over-balance warning", async () => {
    mockApi([{ ...BALANCE_BASE, available: 1 }]);
    render(<ApplyLeaveDialog open onOpenChange={() => {}} onApplied={() => {}} />, { wrapper: makeWrapper() });
    await pickType();

    expect(screen.queryByRole("status")).toBeNull();

    // Mon 2026-01-05 → Tue 2026-01-06: two working days (weekly off = Sunday).
    fireEvent.change(screen.getByLabelText("From"), { target: { value: "2026-01-05" } });
    fireEvent.change(screen.getByLabelText("To"), { target: { value: "2026-01-06" } });

    const warning = screen.getByRole("status");
    expect(warning.textContent).toContain("This request is 2 days but only 1 day available");
    expect(warning.textContent).toContain("negative balance");
  });

  test("a range within the available balance shows no warning", async () => {
    mockApi([{ ...BALANCE_BASE, available: 6 }]);
    render(<ApplyLeaveDialog open onOpenChange={() => {}} onApplied={() => {}} />, { wrapper: makeWrapper() });
    await pickType();

    fireEvent.change(screen.getByLabelText("From"), { target: { value: "2026-01-05" } });
    fireEvent.change(screen.getByLabelText("To"), { target: { value: "2026-01-06" } });

    expect(screen.queryByRole("status")).toBeNull();
  });

  test("a type with no balance row says so instead of implying zero days", async () => {
    mockApi([]);
    render(<ApplyLeaveDialog open onOpenChange={() => {}} onApplied={() => {}} />, { wrapper: makeWrapper() });
    await pickType();
    expect(await screen.findByText("No leave balance is allocated for this type yet.")).not.toBeNull();
    expect(screen.queryByRole("status")).toBeNull();
  });
});

describe("ApplyLeaveDialog — eligibility preview (#110)", () => {
  test("a blocking preview explains why and disables submit", async () => {
    mockApi([BALANCE_BASE], {
      ...PREVIEW_BASE,
      exceedBalance: "BLOCKED",
      blockingReasons: [
        "Not enough leave balance for 2026: 2 day(s) requested but only 1 available (5 used, 0 pending of 6 entitled).",
      ],
    });
    render(<ApplyLeaveDialog open onOpenChange={() => {}} onApplied={() => {}} />, { wrapper: makeWrapper() });
    await pickType();
    fireEvent.change(screen.getByLabelText("From"), { target: { value: "2026-01-05" } });
    fireEvent.change(screen.getByLabelText("To"), { target: { value: "2026-01-06" } });

    const alert = await screen.findByRole("alert");
    expect(alert.textContent).toContain("Not enough leave balance");
    expect(alert.textContent).toContain("5 used");
    const submit = screen.getByRole("button", { name: "Submit request" }) as HTMLButtonElement;
    expect(submit.disabled).toBe(true);
  });

  test("warnings and holiday context are advisory, not blocking", async () => {
    mockApi([BALANCE_BASE], {
      ...PREVIEW_BASE,
      exceedBalance: "NEGATIVE_ALLOWED",
      warnings: ["This type allows a negative balance: 2026 will go to -1 day(s)."],
      weeklyOffDaysInRange: 2,
      holidayDatesInRange: ["2026-01-08"],
      sandwichPolicy: "INCLUDE_HOLIDAYS",
    });
    render(<ApplyLeaveDialog open onOpenChange={() => {}} onApplied={() => {}} />, { wrapper: makeWrapper() });
    await pickType();
    fireEvent.change(screen.getByLabelText("From"), { target: { value: "2026-01-05" } });
    fireEvent.change(screen.getByLabelText("To"), { target: { value: "2026-01-09" } });
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Family function" } });

    expect(await screen.findByText(/allows a negative balance/)).not.toBeNull();
    expect(screen.getByText(/2 weekly-off days and 1 holiday/)).not.toBeNull();
    expect(screen.queryByRole("alert")).toBeNull();
    const submit = screen.getByRole("button", { name: "Submit request" }) as HTMLButtonElement;
    expect(submit.disabled).toBe(false);
  });

  test("a document-required preview prompts for the reference before submit", async () => {
    mockApi([BALANCE_BASE], {
      ...PREVIEW_BASE,
      documentRequired: true,
      documentRequiredAfterDays: 2,
      blockingReasons: ["A supporting document is required for requests longer than 2 days."],
    });
    render(<ApplyLeaveDialog open onOpenChange={() => {}} onApplied={() => {}} />, { wrapper: makeWrapper() });
    await pickType();
    fireEvent.change(screen.getByLabelText("From"), { target: { value: "2026-01-05" } });
    fireEvent.change(screen.getByLabelText("To"), { target: { value: "2026-01-06" } });

    const field = await screen.findByLabelText("Supporting document reference");
    expect(field.getAttribute("aria-invalid")).toBe("true");
    expect(screen.getByText(/Requests longer than 2 days need a supporting document/)).not.toBeNull();
    fireEvent.change(field, { target: { value: "Medical certificate MC-42" } });
    expect((field as HTMLInputElement).value).toBe("Medical certificate MC-42");
  });

  test("half-day mode offers an AM/PM session and sends it", async () => {
    const post = mockApi([BALANCE_BASE]);
    render(<ApplyLeaveDialog open onOpenChange={() => {}} onApplied={() => {}} />, { wrapper: makeWrapper() });
    await pickType();
    fireEvent.change(screen.getByLabelText("From"), { target: { value: "2026-01-05" } });
    fireEvent.click(screen.getByRole("checkbox", { name: /Half day/ }));

    const session = await screen.findByRole("combobox", { name: "Session" });
    fireEvent.pointerDown(session);
    fireEvent.click(session);
    const pm = await screen.findByRole("option", { name: /Afternoon/ });
    fireEvent.pointerUp(pm);
    fireEvent.click(pm);
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Half day errand" } });
    fireEvent.click(screen.getByRole("button", { name: "Submit request" }));

    await waitFor(() =>
      expect(post.mock.calls.some(([url, body]) =>
        url === "/api/v1/tenant/leave/requests"
        && (body as { halfDaySession?: string }).halfDaySession === "PM"
        && (body as { halfDay?: boolean }).halfDay === true
      )).toBe(true)
    );
  });
});
