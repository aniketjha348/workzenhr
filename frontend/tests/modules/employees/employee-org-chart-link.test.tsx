import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import EmployeeDetailPage from "@/modules/employees/ui/EmployeeDetailPage";

// Cross-link from an employee record into the org chart. The deep link
// (?tab=chart&employee=<id>) is consumed by OrgChartSection to open the chart
// on that person's reporting line.

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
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

const EMPLOYEE = {
  id: "e1",
  employeeCode: "E001",
  firstName: "Ada",
  lastName: "Lovelace",
  name: "Ada Lovelace",
  email: "ada@example.com",
  phone: null,
  dateOfBirth: null,
  gender: null,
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

function mockDetail() {
  const spy = spyOn(api, "get").mockImplementation((async (url: string) => {
    if (url.endsWith("/employees/e1")) {
      return {
        employee: EMPLOYEE,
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

describe("Employee detail — View in org chart", () => {
  test("links to the org chart focused on the employee", async () => {
    setTenantPermissions(["employees:read"]);
    mockDetail();
    render(<EmployeeDetailPage employeeId="e1" />, { wrapper: makeWrapper() });

    const link = await screen.findByRole("button", { name: "View in org chart" });
    fireEvent.click(link);

    expect(window.location.pathname).toBe("/app/organization");
    expect(window.location.search).toBe("?tab=chart&employee=e1");
  });
});
