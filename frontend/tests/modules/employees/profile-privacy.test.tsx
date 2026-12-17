import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import EmployeeDetailPage from "@/modules/employees/ui/EmployeeDetailPage";

// Profile privacy: the employee profile masks phone numbers by default and
// reveals them only on request; the real number stays out of the DOM until
// then. Emergency contact appears when the record carries one.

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
        features: { leave: true, attendance: true, payroll: true },
        maintenance: null,
      },
      permissions,
      planModules: ["leave", "payroll"],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

const BASE_EMPLOYEE = {
  id: "e1",
  employeeCode: "E001",
  firstName: "Ada",
  lastName: "Lovelace",
  name: "Ada Lovelace",
  email: "ada@example.com",
  phone: "+91 98765 43210",
  dateOfBirth: "1990-05-12",
  gender: "FEMALE",
  departmentId: "d1",
  departmentName: "Engineering",
  designationId: "des1",
  designationTitle: "Engineer",
  managerId: null,
  employmentType: "FULL_TIME",
  employmentStatus: "ACTIVE",
  joiningDate: "2024-01-01",
  exitDate: null,
  workLocation: "Pune",
  createdAt: "2024-01-01T00:00:00",
};

function mockDetail(overrides: Record<string, unknown> = {}) {
  const employee = { ...BASE_EMPLOYEE, ...overrides };
  const spy = spyOn(api, "get").mockImplementation((async (url: string) => {
    if (url.endsWith("/employees/e1")) {
      return {
        employee,
        department: { id: "d1", name: "Engineering" },
        designation: { id: "des1", title: "Engineer" },
        manager: null,
        salaryStructures: [],
        events: [],
        documents: [],
        balances: [],
      };
    }
    return [];
  }) as never);
  restores.push(() => spy.mockRestore());
}

describe("Employee profile — privacy masking", () => {
  test("phone is masked until revealed", async () => {
    setTenantPermissions(["employees:read"]);
    mockDetail();
    render(<EmployeeDetailPage employeeId="e1" />, { wrapper: makeWrapper() });

    expect(await screen.findByText("••••••••10")).not.toBeNull();
    expect(screen.queryByText(/98765/)).toBeNull();
    expect(screen.getByRole("button", { name: "Copy email" })).not.toBeNull();
    expect(screen.getByRole("button", { name: "Copy employee code" })).not.toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Reveal phone number" }));
    expect(screen.getByText("+91 98765 43210")).not.toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Hide phone number" }));
    expect(screen.queryByText(/98765/)).toBeNull();
  });

  test("emergency contact appears with a masked phone when recorded", async () => {
    setTenantPermissions(["employees:read"]);
    mockDetail({
      emergencyContactName: "Charles Babbage",
      emergencyContactPhone: "9998887776",
    });
    render(<EmployeeDetailPage employeeId="e1" />, { wrapper: makeWrapper() });

    expect(await screen.findByText("Charles Babbage")).not.toBeNull();
    expect(screen.getByText("••••••••76")).not.toBeNull();
    expect(screen.queryByText(/9998887776/)).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Reveal emergency contact phone" }));
    expect(screen.getByText("9998887776")).not.toBeNull();
  });

  test("no emergency rows when the record has no emergency contact", async () => {
    setTenantPermissions(["employees:read"]);
    mockDetail({ phone: null });
    render(<EmployeeDetailPage employeeId="e1" />, { wrapper: makeWrapper() });

    expect((await screen.findAllByText("Date of birth")).length).toBeGreaterThan(0);
    expect(screen.queryByText("Emergency contact")).toBeNull();
    expect(screen.queryByText("Emergency phone")).toBeNull();
    expect(screen.queryByRole("button", { name: /Reveal phone number/ })).toBeNull();
  });
});
