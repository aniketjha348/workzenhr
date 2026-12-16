import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import EssPage from "@/modules/employees/ui/EssPage";
import { FbpCard } from "@/modules/employees/ui/ess/EssFbpCard";
import { BalancesCard } from "@/modules/employees/ui/ess/EssBalancesCard";
import { PayslipsCard } from "@/modules/employees/ui/ess/EssPayslipsCard";
import { EntityActions } from "@/modules/employees/ui/organization/organization-bits";
import { OrgChartSection } from "@/modules/employees/ui/organization/OrgChartSection";
import { OrganizationTabs } from "@/modules/employees/ui/organization/OrganizationTabs";
import { SalaryRevisionDialog } from "@/modules/employees/ui/SalaryRevisionDialog";
import { EmployeeCustomFieldsSection } from "@/modules/employees/ui/EmployeeCustomFieldsSection";
import { SalaryBankSection } from "@/modules/employees/ui/EmployeeFormSalaryLoginSections";
import { blankForm } from "@/modules/employees/ui/employee-form-utils";
import type { PayslipDTO } from "@/modules/payroll/types";

// Task F (Employees) characterization — P14 audit-and-fix. RED first:
// G04 FBP not-linked flash, G05 proofs error, G09 entity names, G16 ESS
// gate, G17 org-chart buttons, G18 custom-fields tab, G20 progressbar,
// G22 representative dialog error wiring, G23 custom-field hint wiring,
// G10 contextual payslip labels, G26 switch aria-labels.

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

function noop() {}

describe("G04 — FBP card shows skeleton (not 'not linked') while profile unknown", () => {
  test("unknown profile -> skeleton, no not-linked copy", async () => {
    const { container } = render(<FbpCard employeeId={null} employeeIdKnown={false} />, { wrapper: makeWrapper() });
    await waitFor(() => expect(container.querySelector('[data-slot="skeleton"]')).not.toBeNull());
    expect(screen.queryByText(/account is linked/) === null).toBe(true);
  });

  test("settled profile without employee -> not-linked copy", async () => {
    render(<FbpCard employeeId={null} employeeIdKnown />, { wrapper: makeWrapper() });
    expect(await screen.findByText(/account is linked/)).not.toBeNull();
  });
});

describe("G05 — FBP proofs-query failure renders retry instead of misstating proof status", () => {
  test("proofs query rejects -> alert + Try again", async () => {
    silenceConsoleError();
    setTenantPermissions(["ess:access"]);
    mockGet((url) => {
      if (url.includes("fbp-proofs/me")) throw new Error("Proofs boom");
      if (url.includes("fbp-allocations/me")) return [];
      return [];
    });
    render(<FbpCard employeeId="e1" employeeIdKnown />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Proofs boom")).not.toBeNull();
    expect(screen.getByRole("alert")).not.toBeNull();
    expect(screen.getByRole("button", { name: "Try again" })).not.toBeNull();
  });
});

describe("G09 — EntityActions announce the entity name", () => {
  test("edit/delete buttons are named with the entity", () => {
    render(<EntityActions name="Engineering" onEdit={noop} onDelete={noop} />);
    expect(screen.getByRole("button", { name: "Edit Engineering" })).not.toBeNull();
    expect(screen.getByRole("button", { name: "Delete Engineering" })).not.toBeNull();
  });
});

describe("G16 — EssPage requires ess:access", () => {
  test("no ess:access -> RestrictedState and ESS query never fires", async () => {
    silenceConsoleError();
    setTenantPermissions([]);
    const spy = mockGet((url) => {
      if (url === "/api/v1/tenant/ess") {
        return {
          todayAttendance: null,
          balances: [],
          myRequests: [],
          payslips: [],
          announcements: [],
          holidays: [],
          profile: { employeeId: "e1", name: "Test User", employeeCode: "E001", designation: null, department: null, joiningDate: "2026-01-01" },
        };
      }
      return { rows: [] };
    });
    render(<EssPage />, { wrapper: makeWrapper() });
    expect(await screen.findByText("You do not have access")).not.toBeNull();
    const urls = spy.mock.calls.map((c) => String(c[0]));
    expect(urls.some((u) => u.includes("/api/v1/tenant/ess"))).toBe(false);
  });
});

describe("G17 + G21 — org-chart nodes non-interactive without employees:read", () => {
  test("canOpenProfile=false renders div cards (no employee buttons) inside a labelled region", async () => {
    mockGet((url) => {
      if (url.includes("/org-chart")) {
        return {
          nodes: [
            { id: "e1", name: "Ada Lovelace", employeeCode: "E001", designationTitle: "CEO", departmentName: "Exec", managerId: null },
            { id: "e2", name: "Grace Hopper", employeeCode: "E002", designationTitle: "CTO", departmentName: "Exec", managerId: "e1" },
          ],
          departments: [],
        };
      }
      return { rows: [] };
    });
    const { container } = render(<OrgChartSection canOpenProfile={false} />, { wrapper: makeWrapper() });
    await screen.findByText("Ada Lovelace");
    expect(screen.queryByRole("button", { name: /Ada Lovelace/ }) === null).toBe(true);
    const region = container.querySelector('[aria-label="Organization chart"]');
    expect(region === null).toBe(false);
    expect(region?.getAttribute("tabindex")).toBe("0");
  });
});

describe("G18 — Custom fields tab hidden without employees:read", () => {
  test("canReadEmployees=false hides the Custom fields trigger", async () => {
    render(
      <OrganizationTabs
        departments={[]}
        departmentTree={[]}
        designations={[]}
        grades={[]}
        teams={[]}
        locations={[]}
        isLoading={false}
        canWrite={false}
        designationColumns={[]}
        canOpenProfile={false}
        canReadEmployees={false}
        onAddDepartment={noop}
        onEditDepartment={noop}
        onDeleteDepartment={noop}
        onAddDesignation={noop}
        onAddGrade={noop}
        onEditGrade={noop}
        onDeleteGrade={noop}
        onAddTeam={noop}
        onEditTeam={noop}
        onDeleteTeam={noop}
        onAddLocation={noop}
        onEditLocation={noop}
        onDeleteLocation={noop}
      />,
      { wrapper: makeWrapper() },
    );
    await screen.findByRole("tab", { name: "Departments" });
    expect(screen.queryByRole("tab", { name: "Custom fields" }) === null).toBe(true);
  });
});

describe("G20 — leave balance bar is a named progressbar", () => {
  test("progressbar exposes value/min/max and a label", async () => {
    render(
      <BalancesCard
        balances={[
          { leaveTypeId: "t1", leaveTypeName: "Annual", colorKey: "emerald", year: 2026, entitled: 20, used: 8, pending: 2, carriedForward: 0, available: 10 },
        ]}
      />,
    );
    const bar = await screen.findByRole("progressbar", { name: /Annual/ });
    expect(bar.getAttribute("aria-valuenow")).toBe("8");
    expect(bar.getAttribute("aria-valuemin")).toBe("0");
    expect(bar.getAttribute("aria-valuemax")).toBe("20");
  });
});

describe("G22 (representative) — SalaryRevisionDialog invalid submit wires field errors", () => {
  test("empty basic/hra submit marks Basic invalid with described error text", async () => {
    render(<SalaryRevisionDialog open onOpenChange={noop} employeeId="e1" current={null} />, { wrapper: makeWrapper() });
    fireEvent.click(screen.getByRole("button", { name: "Save revision" }));
    const basic = await screen.findByLabelText(/Basic \(monthly\)/);
    await waitFor(() => expect(basic.getAttribute("aria-invalid")).toBe("true"));
    const describedBy = basic.getAttribute("aria-describedby") ?? "";
    expect(describedBy).not.toBe("");
    const errEl = document.getElementById(describedBy.split(" ")[0]);
    expect(errEl?.textContent).toContain("required");
  });
});

describe("G23 + G06 — custom-field hint reaches the inner control; empty state uses EmptyState", () => {
  test("sensitive text field: hint id is on the Input via aria-describedby", async () => {
    mockGet((url) => {
      if (url.includes("/custom-fields")) {
        return [
          {
            fieldDefId: "d1",
            fieldKey: "blood_group",
            label: "Blood group",
            fieldType: "TEXT",
            options: null,
            required: false,
            sensitive: true,
            value: "O+",
            masked: false,
            hasValue: true,
            section: null,
          },
        ];
      }
      return [];
    });
    render(<EmployeeCustomFieldsSection employeeId="e1" canWrite />, { wrapper: makeWrapper() });
    const input = await screen.findByLabelText(/Blood group/);
    const describedBy = input.getAttribute("aria-describedby") ?? "";
    expect(describedBy).not.toBe("");
    const hintEl = document.getElementById(describedBy.split(" ").find((id) => document.getElementById(id)?.textContent?.includes("Sensitive")) ?? "");
    expect(hintEl?.textContent).toContain("Sensitive field");
  });

  test("empty custom fields renders EmptyState heading instead of plain paragraph", async () => {
    mockGet(() => []);
    render(<EmployeeCustomFieldsSection employeeId="e1" canWrite />, { wrapper: makeWrapper() });
    const heading = await screen.findByRole("heading", { name: /No custom fields/ });
    expect(heading).not.toBeNull();
  });
});

describe("G10 — ESS payslip View buttons carry period context", () => {
  test("each View button is named with its payslip period", async () => {
    setTenantPermissions(["ess:access"]);
    const payslip = (id: string, month: number): PayslipDTO =>
      ({
        id,
        payrollRunId: "r1",
        periodMonth: month,
        periodYear: 2026,
        employeeId: "e1",
        employeeName: "Test User",
        employeeCode: "E001",
        workingDays: 22,
        paidDays: 22,
        lopDays: 0,
        basic: 10000,
        hra: 5000,
        allowances: 1000,
        variablePay: 0,
        gross: 16000,
        pfEmployee: 1000,
        esiEmployee: 0,
        tds: 500,
        professionalTax: 200,
        net: 14300,
        hasArrears: false,
      }) as PayslipDTO;
    render(<PayslipsCard payslips={[payslip("p1", 12), payslip("p2", 11)]} />, { wrapper: makeWrapper() });
    expect(await screen.findByRole("button", { name: /View payslip December 2026/ })).not.toBeNull();
    expect(screen.getByRole("button", { name: /View payslip November 2026/ })).not.toBeNull();
  });
});

describe("G26 — EPS/PF-exempt switches carry aria-labels", () => {
  test("both salary switches expose aria-label matching visible text", () => {
    render(<SalaryBankSection form={blankForm()} set={noop as never} />);
    const eps = screen.getByRole("switch", { name: /EPS member/ });
    expect(eps.getAttribute("aria-label")).toContain("EPS member");
    const pf = screen.getByRole("switch", { name: /PF exempt/ });
    expect(pf.getAttribute("aria-label")).toContain("PF exempt");
  });
});
