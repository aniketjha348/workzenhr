import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import { RunDetail } from "@/modules/payroll/ui/PayrollRunDetail";
import { StructuresTab } from "@/modules/payroll/ui/SalaryStructures";
import { TaxProfilesTab } from "@/modules/payroll/ui/EmployeeTaxProfiles";
import { ProofsDialog } from "@/modules/payroll/ui/TaxProofsDialog";
import { LopInputs } from "@/modules/payroll/ui/PayrollLopInputs";
import { TaxCertificatesTab } from "@/modules/payroll/ui/TaxCertificatesTab";
import { PayrollRunSummary } from "@/modules/payroll/ui/PayrollRunSummary";
import { LoanDetailDialog } from "@/modules/payroll/ui/LoanDetailDialog";
import { PayslipArrearsBreakup } from "@/modules/payroll/ui/PayslipArrears";
import { buildLoanColumns } from "@/modules/payroll/ui/LoanListColumns";
import type { PayrollRunDTO, EmployeeLoanDTO, EmployeeLoanDetailDTO, PayslipArrearsDTO } from "@/modules/payroll/types";
import type { TaxRow } from "@/modules/payroll/ui/TaxProfileShared";

// Task F (Payroll) characterization — P14 audit-and-fix. RED first: P-03
// run-detail error state, P-01/P-02 process gates, P-04 options error,
// P-06 dialog/tab states, P-07 overflow wrappers, P-09 focus rings, P-11
// stepper semantics. happy-dom cannot verify layout/contrast.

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

const run: PayrollRunDTO = {
  id: "run1",
  periodMonth: 12,
  periodYear: 2026,
  status: "DRAFT",
  payGroupId: null,
  runType: "REGULAR",
  workingDays: 22,
  employeeCount: 3,
  totalGross: 90000,
  totalDeductions: 10000,
  totalNet: 80000,
  employerCost: 95000,
  processedBy: null,
  approvedBy: null,
  paidAt: null,
  createdAt: "2026-12-01T00:00:00Z",
};

function noop() {}

describe("P-03 — run-detail query error renders retry, not perpetual skeleton", () => {
  test("run query rejects -> InlineErrorMessage alert + Try again", async () => {
    silenceConsoleError();
    mockGet((url) => {
      if (url.includes("/payroll/runs/run1")) throw new Error("Run boom");
      if (url.includes("/payroll/pay-groups")) return [];
      return { rows: [] };
    });
    render(
      <RunDetail runId="run1" onBack={noop} canProcess canApprove={false} onCancelDraft={noop} cancelling={null} onConfirmCancel={async () => {}} />,
      { wrapper: makeWrapper() },
    );
    expect(await screen.findByText("Run boom")).not.toBeNull();
    expect(screen.getByRole("alert")).not.toBeNull();
    expect(screen.getByRole("button", { name: "Try again" })).not.toBeNull();
  });
});

describe("P-01 — SalaryStructures New revision gated on payroll:process", () => {
  test("read-only user sees the process-permission hint and a disabled button", async () => {
    setTenantPermissions(["payroll:read_all"]);
    mockGet((url) => {
      if (url.includes("/employees/options")) return { rows: [{ id: "e9", name: "Grace Hopper", employeeCode: "E009" }] };
      return { rows: [] };
    });
    render(<StructuresTab />, { wrapper: makeWrapper() });
    expect(await screen.findByText(/payroll:process/)).not.toBeNull();
    const btn = screen.getByRole("button", { name: /New revision/ }) as HTMLButtonElement;
    expect(btn.disabled).toBe(true);
  });

  test("process user sees no permission hint", async () => {
    setTenantPermissions(["payroll:read_all", "payroll:process"]);
    mockGet((url) => {
      if (url.includes("/employees/options")) return { rows: [{ id: "e9", name: "Grace Hopper", employeeCode: "E009" }] };
      return { rows: [] };
    });
    render(<StructuresTab />, { wrapper: makeWrapper() });
    await waitFor(() => expect(screen.getByRole("button", { name: /New revision/ })).not.toBeNull());
    expect(screen.queryByText(/needs the payroll:process permission/) === null).toBe(true);
  });
});

const taxRow: TaxRow = {
  employeeId: "e9",
  employeeCode: "E009",
  employeeName: "Grace Hopper",
  pan: "ABCDE1234F",
  dateOfBirth: null,
  regime: "NEW",
  hasProfile: true,
  grossSalary: 1200000,
  basic: 0,
  hra: 0,
  allowances: 0,
  pfEmployee: 0,
  professionalTax: 0,
  tdsDeducted: 50000,
  rentPaidAnnual: 0,
  metroCity: false,
  priorEmployerIncome: 0,
  priorEmployerTds: 0,
  otherIncome: 0,
  housePropertyLoss: 0,
  declarationStatus: "SUBMITTED",
  proofCount: 1,
  flags: [],
  declarations: {},
};

function mockTaxProfiles() {
  return mockGet((url) => {
    if (url.includes("/payroll/tax-profiles")) {
      return { financialYear: "2026-27", rows: [taxRow], totals: { employees: 1, withProfile: 1, gross: 1200000, tds: 50000, flagged: 0 } };
    }
    return { rows: [] };
  });
}

describe("P-02 — tax profile review/edit actions gated on payroll:process", () => {
  test("read-only user sees no Verify/Reject/Edit/Proofs affordances", async () => {
    setTenantPermissions(["payroll:read_all"]);
    mockTaxProfiles();
    render(<TaxProfilesTab />, { wrapper: makeWrapper() });
    await screen.findByText("Grace Hopper");
    expect(screen.queryByRole("button", { name: "Verify" }) === null).toBe(true);
    expect(screen.queryByRole("button", { name: "Reject" }) === null).toBe(true);
    expect(screen.queryByRole("button", { name: /Edit/ }) === null).toBe(true);
    expect(screen.queryByRole("button", { name: "Proofs" }) === null).toBe(true);
  });

  test("process user keeps Verify/Reject/Edit/Proofs affordances", async () => {
    setTenantPermissions(["payroll:read_all", "payroll:process"]);
    mockTaxProfiles();
    render(<TaxProfilesTab />, { wrapper: makeWrapper() });
    expect(await screen.findByRole("button", { name: "Verify" })).not.toBeNull();
    expect(screen.getByRole("button", { name: "Reject" })).not.toBeNull();
    expect(screen.getByRole("button", { name: /Edit/ })).not.toBeNull();
    expect(screen.getByRole("button", { name: "Proofs" })).not.toBeNull();
  });

  test("proofs dialog review buttons hidden without payroll:process", async () => {
    setTenantPermissions(["payroll:read_all"]);
    mockGet((url) => {
      if (url.includes("/tax-profiles/proofs")) {
        return { rows: [{ id: "p1", employeeId: "e9", financialYear: "2026-27", section: "80C", label: "PF", amount: 1000, status: "SUBMITTED", createdByEmail: null, reviewedByEmail: null, reviewNote: null }] };
      }
      return { rows: [] };
    });
    render(<ProofsDialog row={taxRow} financialYear="2026-27" onClose={noop} onReviewed={noop} />, { wrapper: makeWrapper() });
    await screen.findByText(/80C · PF/);
    expect(screen.queryByRole("button", { name: "Verify" }) === null).toBe(true);
    expect(screen.queryByRole("button", { name: "Reject" }) === null).toBe(true);
  });
});

describe("P-04 + P-06 — auxiliary/dialog error surfaces", () => {
  test("LOP employee-options failure surfaces an alert, not a silent empty select", async () => {
    silenceConsoleError();
    mockGet(() => {
      throw new Error("Options boom");
    });
    render(<LopInputs entries={[]} onChange={noop} />, { wrapper: makeWrapper() });
    expect(await screen.findByText(/Options boom|Couldn't load employees/i)).not.toBeNull();
    expect(screen.getByRole("alert")).not.toBeNull();
  });

  test("tax proofs dialog error renders InlineErrorMessage with retry", async () => {
    silenceConsoleError();
    mockGet(() => {
      throw new Error("Proofs boom");
    });
    render(<ProofsDialog row={taxRow} financialYear="2026-27" onClose={noop} onReviewed={noop} />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Proofs boom")).not.toBeNull();
    expect(screen.getByRole("alert")).not.toBeNull();
    expect(screen.getByRole("button", { name: "Try again" })).not.toBeNull();
  });

  test("tax certificates loading shows skeletons, not bare loading text", async () => {
    setTenantPermissions(["payroll:read_all", "payroll:process"]);
    mockGet((url) => {
      if (url.includes("/tax-certificates")) return new Promise(() => {});
      return { rows: [] };
    });
    const { container } = render(<TaxCertificatesTab />, { wrapper: makeWrapper() });
    await waitFor(() => expect(container.querySelector('[data-slot="skeleton"]')).not.toBeNull());
    expect(screen.queryByText(/Loading certificates/) === null).toBe(true);
  });
});

describe("P-07 — native tables wrapped in overflow-x-auto", () => {
  test("loan EMI table wrapper scrolls horizontally", async () => {
    const detail: EmployeeLoanDetailDTO = {
      id: "l1",
      employeeId: "e9",
      employeeName: "Grace Hopper",
      employeeCode: "E009",
      kind: "PERSONAL",
      principal: 100000,
      interestRate: 12,
      emiAmount: 9000,
      tenureMonths: 12,
      startDate: "2026-01-01",
      outstandingPrincipal: 50000,
      status: "ACTIVE",
      reason: null,
      createdByEmail: null,
      approvedByEmail: null,
      approvedAt: null,
      closedAt: null,
      createdAt: "2026-01-01T00:00:00Z",
      installments: [
        { id: "i1", periodMonth: 1, periodYear: 2026, principalPortion: 7000, interestPortion: 2000, amount: 9000, status: "PAID", payrollRunId: null, recoveredAt: "2026-02-01" },
      ],
    };
    const { container } = render(
      <LoanDetailDialog detail={detail} loading={false} canApprove={false} canProcess={false} approving={false} cancelling={false} settling={false} onApprove={noop} onCancel={noop} onSettle={noop} onClose={noop} />,
      { wrapper: makeWrapper() },
    );
    const table = await screen.findByRole("table");
    const wrap = table.closest("div");
    expect(wrap?.className).toContain("overflow-x-auto");
    expect(document.body.textContent).toContain("Grace Hopper");
    void container;
  });

  test("arrears breakup tables wrapped in overflow-x-auto", async () => {
    const arrears: PayslipArrearsDTO = {
      payslipId: "ps1",
      payrollRunId: null,
      employeeId: "e9",
      hasArrears: true,
      lines: [
        {
          id: "a1",
          periodYear: 2026,
          periodMonth: 10,
          kind: null,
          componentKey: "BASIC",
          category: null,
          finalizedAmount: 40000,
          revisedAmount: 44000,
          deltaAmount: 4000,
        },
      ],
    };
    const { container } = render(<PayslipArrearsBreakup arrears={arrears} />);
    const table = container.querySelector("table");
    expect(table?.closest("div")?.className).toContain("overflow-x-auto");
  });
});

describe("P-09 — raw buttons carry focus-visible rings", () => {
  test("loan list View button has focus-visible ring classes", () => {
    const loan: EmployeeLoanDTO = {
      id: "l1",
      employeeId: "e9",
      employeeName: "Grace Hopper",
      employeeCode: "E009",
      kind: "PERSONAL",
      principal: 100000,
      interestRate: 12,
      emiAmount: 9000,
      tenureMonths: 12,
      startDate: "2026-01-01",
      outstandingPrincipal: 50000,
      status: "ACTIVE",
      reason: null,
      createdByEmail: null,
      approvedByEmail: null,
      approvedAt: null,
      closedAt: null,
      createdAt: "2026-01-01T00:00:00Z",
    };
    const cols = buildLoanColumns(noop as never);
    const viewCol = cols.find((c) => c.key === "view")!;
    render(<>{viewCol.render?.(loan) ?? null}</>);
    const btn = screen.getByRole("button", { name: "View" });
    expect(btn.className).toContain("focus-visible:ring-2");
    expect(btn.className).toContain("rounded-md");
  });
});

describe("P-11 — run stepper exposes progress semantics", () => {
  test("stepper is labelled and marks the current step", async () => {
    const { container } = render(<PayrollRunSummary run={run} stepIndex={0} payGroupName={null} />);
    const labelled = container.querySelector('[aria-label="Payroll run progress"]');
    expect(labelled === null).toBe(false);
    const current = container.querySelector('[aria-current="step"]');
    expect(current === null).toBe(false);
    expect(current?.textContent).toContain("Draft");
  });
});
