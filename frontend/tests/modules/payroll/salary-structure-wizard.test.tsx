import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import { StructuresTab } from "@/modules/payroll/ui/SalaryStructures";

// Issue #107: the salary-structure revision dialog follows the two-step
// FormWizard pattern shipped for employee add (#17): numbers first, then
// effective date + review, with the write only on the last step.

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

function mockPost(handler: (url: string, body: unknown) => unknown) {
  const spy = spyOn(api, "post").mockImplementation((async (url: string, body: unknown) => handler(url, body)) as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

function setPermissions(permissions: string[]) {
  const me: MePayload = {
    userType: "tenant",
    platform: null,
    tenant: {
      userType: "tenant",
      user: {
        id: "u1",
        name: "Test User",
        email: "hr@example.com",
        role: "HR",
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
        features: { payroll: true },
        maintenance: null,
      },
      permissions,
      planModules: ["payroll"],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

async function openRevisionDialog() {
  render(<StructuresTab />, { wrapper: makeWrapper() });

  const trigger = await screen.findByRole("combobox", { name: "Pick an employee" });
  fireEvent.pointerDown(trigger);
  fireEvent.click(trigger);
  const option = await screen.findByRole("option", { name: /Grace Hopper/ });
  fireEvent.pointerUp(option);
  fireEvent.click(option);

  const newRevision = await screen.findByRole("button", { name: /New revision/ });
  await waitFor(() => expect((newRevision as HTMLButtonElement).disabled).toBe(false));
  fireEvent.click(newRevision);
}

describe("SalaryStructures — two-step revision wizard", () => {
  test("Next is blocked until Basic is filled, then the review step submits one payload", async () => {
    setPermissions(["payroll:read_all", "payroll:process"]);
    mockGet((url) => {
      if (url.includes("/employees/options")) {
        return { rows: [{ id: "e9", name: "Grace Hopper", employeeCode: "E009" }] };
      }
      return [];
    });
    const posted: Array<{ url: string; body: unknown }> = [];
    mockPost((url, body) => {
      posted.push({ url, body });
      return { id: "s1" };
    });

    await openRevisionDialog();
    expect(await screen.findByText(/New salary revision/)).not.toBeNull();

    // Step 1 (Pay) only: no effective-date field yet.
    expect(document.getElementById("st-effective")).toBeNull();

    // Basic is required to advance, with an explicit message (not a silent block).
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    expect(document.getElementById("st-effective")).toBeNull();
    expect(screen.getByText("Enter the monthly basic pay to continue.")).not.toBeNull();

    fireEvent.change(screen.getByLabelText("Basic (monthly)"), { target: { value: "45000" } });
    fireEvent.change(screen.getByLabelText("HRA (monthly)"), { target: { value: "22500" } });
    fireEvent.click(screen.getByRole("button", { name: "Next" }));

    // Step 2 (Effective date) with the review summary (the employee name also
    // appears in the picker trigger, so only assert presence here).
    expect(document.getElementById("st-effective")).not.toBeNull();
    expect(screen.getAllByText("Grace Hopper (E009)").length).toBeGreaterThan(0);
    expect(screen.getByText("₹67,500")).not.toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Record revision" }));

    await waitFor(() => expect(posted.length).toBe(1));
    expect(posted[0].url).toBe("/api/v1/tenant/payroll/structures");
    expect(posted[0].body).toMatchObject({
      employeeId: "e9",
      basicMonthly: 45000,
      hraMonthly: 22500,
      otherAllowancesMonthly: 0,
      variablePayMonthly: 0,
    });
  });
});
