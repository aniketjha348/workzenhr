import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { ApplyLeaveDialog } from "@/modules/leave/ui/ApplyLeaveDialog";

// Apply-leave balance awareness: the type select and the day summary show the
// employee's available balance for the chosen type (and flag an over-balance
// range) so a request is not written blind. Server recount stays authoritative.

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

function mockApi(balances: unknown[]) {
  const spy = spyOn(api, "get").mockImplementation((async (url: string) => {
    if (url.includes("/leave/types")) return { rows: [LEAVE_TYPE] };
    if (url.includes("/leave/balances")) return { year: 2026, rows: balances };
    if (url.includes("/leave/holidays")) return { rows: [] };
    if (url.includes("/tenant/settings")) return { organization: { weeklyOffDays: [0] } };
    return { rows: [] };
  }) as never);
  restores.push(() => spy.mockRestore());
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
