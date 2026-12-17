import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import { EmployeeFormDialog } from "@/modules/employees/ui/EmployeeFormDialog";

// Create-mode wizard: Personal -> Job -> Salary & access, with per-step
// validation and Enter/Next advancing instead of submitting early.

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

function setOwnerPermissions(permissions: string[]) {
  const me: MePayload = {
    userType: "tenant",
    platform: null,
    tenant: {
      userType: "tenant",
      user: {
        id: "u1",
        name: "Test Owner",
        email: "owner@example.com",
        role: "OWNER",
        status: "ACTIVE",
        employeeId: null,
        mustChangePassword: false,
      },
      tenant: {
        id: "tn1",
        name: "Acme",
        slug: "acme",
        logoText: null,
        brandColor: "#047f59",
        status: "ACTIVE",
        planName: "Pro",
        planKey: "pro",
        trialEndsAt: null,
        features: { attendance: true, leave: true, payroll: true },
        maintenance: null,
      },
      permissions,
      planModules: ["attendance", "leave", "payroll"],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

function mockApiGet() {
  const spy = spyOn(api, "get").mockImplementation((async (url: string) => {
    if (url.includes("/organization")) return { departments: [], designations: [] };
    if (url.includes("/employees/options")) return { rows: [] };
    return [];
  }) as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

describe("EmployeeFormDialog create wizard", () => {
  test("steps through Personal -> Job -> Salary & access with per-step validation", async () => {
    setOwnerPermissions(["employees:read", "employees:create", "employees:read_salary"]);
    const getSpy = mockApiGet();

    render(<EmployeeFormDialog open onOpenChange={() => {}} />, { wrapper: makeWrapper() });
    // Both option queries (organization + employee options) settle inside act.
    await waitFor(() => expect(getSpy.mock.calls.length).toBeGreaterThanOrEqual(2));
    await act(async () => {});

    // Step 1 — Personal only.
    expect(screen.getByRole("navigation", { name: "Form steps" })).not.toBeNull();
    expect(document.getElementById("emp-first-name")).not.toBeNull();
    expect(document.getElementById("emp-joining-date")).toBeNull();

    // Empty Next is blocked by the step validator and focuses the field.
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    expect(await screen.findByText("First name is required.")).not.toBeNull();
    expect(document.getElementById("emp-joining-date")).toBeNull();

    fireEvent.change(document.getElementById("emp-first-name")!, { target: { value: "Ananya" } });
    fireEvent.change(document.getElementById("emp-last-name")!, { target: { value: "Rao" } });
    fireEvent.click(screen.getByRole("button", { name: "Next" }));

    // Step 2 — Job only.
    expect(document.getElementById("emp-joining-date")).not.toBeNull();
    expect(document.getElementById("emp-first-name")).toBeNull();

    // Joining date is required on the Job step.
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    expect(await screen.findByText("Joining date is required.")).not.toBeNull();
    expect(document.getElementById("emp-salary-monthly")).toBeNull();

    fireEvent.change(document.getElementById("emp-joining-date")!, { target: { value: "2026-12-01" } });
    fireEvent.click(screen.getByRole("button", { name: "Next" }));

    // Step 3 — Salary & access carries the submit button.
    expect(document.getElementById("emp-salary-monthly")).not.toBeNull();
    expect(screen.getByText("Workspace login")).not.toBeNull();
    expect(screen.getByRole("button", { name: "Create employee" })).not.toBeNull();

    // Back returns to Job, and the completed Personal step is jumpable.
    fireEvent.click(screen.getByRole("button", { name: /Back/ }));
    expect(document.getElementById("emp-joining-date")).not.toBeNull();
    fireEvent.click(screen.getByRole("button", { name: /Personal/ }));
    expect(document.getElementById("emp-first-name")).not.toBeNull();
  });
});
