import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import { RunDetail } from "@/modules/payroll/ui/PayrollRunDetail";
import { RunVariancePanel } from "@/modules/payroll/ui/PayrollRunVariance";
import { PayrollApproveDialog } from "@/modules/payroll/ui/PayrollApproveDialog";
import { parseLopImport } from "@/modules/payroll/ui/PayrollLopInputs";
import { payrollRunGuidance } from "@/modules/payroll/ui/payroll-run-state";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import type { PayrollRunDTO, PayrollRunVarianceDTO } from "@/modules/payroll/types";

// Issue #106 cockpit: state-driven primary action, collapsed secondary
// actions, variance panel and approval consent. The guidance/import parsers
// are pure and tested directly; the rendered tests pin the wiring.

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

function setTenantSession(role: string, permissions: string[], email = "hr@example.com") {
  const me: MePayload = {
    userType: "tenant",
    platform: null,
    tenant: {
      userType: "tenant",
      user: {
        id: "u1", name: "Test User", email, role, status: "ACTIVE",
        employeeId: "e1", mustChangePassword: false,
      },
      tenant: {
        id: "tn1", name: "Acme", slug: "acme", logoText: null, brandColor: "#111111",
        status: "ACTIVE", planName: "Pro", planKey: "pro", trialEndsAt: null,
        features: { payroll: true }, maintenance: null,
      },
      permissions,
      planModules: ["payroll"],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

const draftRun: PayrollRunDTO = {
  id: "run1",
  periodMonth: 12,
  periodYear: 2026,
  status: "DRAFT",
  payGroupId: null,
  runType: "REGULAR",
  workingDays: 22,
  employeeCount: 2,
  totalGross: 90000,
  totalDeductions: 10000,
  totalNet: 80000,
  employerCost: 95000,
  processedBy: null,
  approvedBy: null,
  paidAt: null,
  createdAt: "2026-12-01T00:00:00Z",
};

const noop = () => {};

describe("payrollRunGuidance — one primary action per state", () => {
  const allowed = { canProcess: true, canApprove: true, isPreparer: false, isOwner: false };

  test("draft -> submit, pending -> approve, approved -> record payment, paid -> lock", () => {
    expect(payrollRunGuidance({ status: "DRAFT" }, allowed).primary?.kind).toBe("submit");
    expect(payrollRunGuidance({ status: "PENDING_APPROVAL" }, allowed).primary?.kind).toBe("approve");
    expect(payrollRunGuidance({ status: "APPROVED" }, allowed).primary?.kind).toBe("record-payment");
    expect(payrollRunGuidance({ status: "PAID" }, allowed).primary?.kind).toBe("lock");
  });

  test("a preparer cannot approve their own run unless OWNER", () => {
    const preparer = { ...allowed, isPreparer: true };
    const blocked = payrollRunGuidance({ status: "PENDING_APPROVAL" }, preparer);
    expect(blocked.primary?.disabled).toBe(true);
    expect(blocked.hint).toContain("another approver");
    expect(payrollRunGuidance({ status: "PENDING_APPROVAL" }, { ...preparer, isOwner: true }).primary?.disabled).toBe(false);
  });

  test("missing permission disables the primary and says which one", () => {
    const reader = { canProcess: false, canApprove: false, isPreparer: false, isOwner: false };
    const draft = payrollRunGuidance({ status: "DRAFT" }, reader);
    expect(draft.primary?.disabled).toBe(true);
    expect(draft.hint).toContain("payroll:process");
  });

  test("terminal states have no primary and explain why", () => {
    const locked = payrollRunGuidance({ status: "LOCKED" }, allowed);
    expect(locked.primary).toBeNull();
    expect(locked.hint).toContain("locked");
    expect(payrollRunGuidance({ status: "REVERSED" }, allowed).hint).toContain("reversed");
    expect(payrollRunGuidance({ status: "CANCELLED" }, allowed).hint).toContain("cancelled");
  });
});

describe("parseLopImport — bulk LOP entry", () => {
  const options: EmployeeOptionDTO[] = [
    { id: "e1", name: "Grace Hopper", firstName: "Grace", lastName: "Hopper", employeeCode: "E001", employmentStatus: "ACTIVE" },
    { id: "e2", name: "Ada Lovelace", firstName: "Ada", lastName: "Lovelace", employeeCode: "E002", employmentStatus: "ACTIVE" },
  ];

  test("matches code, id or name and normalizes days", () => {
    const result = parseLopImport("E001, 2\nAda Lovelace;0.5", options);
    expect(result.errors).toEqual([]);
    expect(result.entries).toEqual([
      { employeeId: "e1", days: "2" },
      { employeeId: "e2", days: "0.5" },
    ]);
    expect(parseLopImport("e2, 1", options).entries).toEqual([{ employeeId: "e2", days: "1" }]);
  });

  test("skips headers/comments and reports unknown, duplicate and invalid lines", () => {
    const result = parseLopImport(
      "# LOP\nemployeeCode,days\nE001,2\nE001,1\nNOPE,2\nE002,99\nE002,abc",
      options,
    );
    expect(result.entries).toEqual([{ employeeId: "e1", days: "2" }]);
    expect(result.errors).toHaveLength(4);
    expect(result.errors[0]).toContain("appears more than once");
    expect(result.errors[1]).toContain('no employee matches "NOPE"');
    expect(result.errors[2]).toContain("between 0 and 31");
    expect(result.errors[3]).toContain('expected "employee, days"');
  });
});

const variance: PayrollRunVarianceDTO = {
  runId: "run1",
  periodMonth: 12,
  periodYear: 2026,
  runType: "REGULAR",
  payGroupId: null,
  previousRunId: "run0",
  previousPeriodMonth: 11,
  previousPeriodYear: 2026,
  headcount: { current: 3, previous: 2, delta: 1 },
  gross: { current: 120000, previous: 90000, delta: 30000 },
  deductions: { current: 20000, previous: 15000, delta: 5000 },
  net: { current: 100000, previous: 75000, delta: 25000 },
  tds: { current: 5000, previous: 4000, delta: 1000 },
  employerCost: { current: 140000, previous: 100000, delta: 40000 },
  employees: [
    { employeeId: "e1", change: "NEW", currentGross: 30000, previousGross: 0, grossDelta: 30000, currentNet: 25000, previousNet: 0, netDelta: 25000 },
  ],
};

function stubRunDetail(run: PayrollRunDTO) {
  return mockGet((url) => {
    if (url.includes("validation-report")) return { runId: run.id, errors: [], warnings: [] };
    if (url.includes("/variance")) return variance;
    if (url.includes("/payroll/pay-groups")) return [];
    if (url.includes(`/payroll/runs/${run.id}`)) {
      return { run, payslips: [], totalPayslips: 0, page: 1, pageSize: 100 };
    }
    return { rows: [] };
  });
}

describe("RunDetail cockpit", () => {
  test("one primary CTA; recalculate and exports live behind the overflow", async () => {
    setTenantSession("HR", ["payroll:read_all", "payroll:process", "payroll:approve"]);
    stubRunDetail(draftRun);
    render(<RunDetail runId="run1" onBack={noop} canProcess canApprove onCancelDraft={noop} cancelling={null} onConfirmCancel={async () => {}} />, { wrapper: makeWrapper() });

    expect(await screen.findByRole("button", { name: "Submit for approval" })).not.toBeNull();
    expect(screen.queryByText("Recalculate…")).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "More run actions" }));
    expect(await screen.findByText("Recalculate…")).not.toBeNull();
    expect(screen.getByText("Payslip CSV")).not.toBeNull();
    expect(screen.getByText("PF ECR")).not.toBeNull();
  });

  test("maker-checker disables Approve for the preparer with an explanation", async () => {
    setTenantSession("HR", ["payroll:read_all", "payroll:process", "payroll:approve"]);
    const submitted = { ...draftRun, status: "PENDING_APPROVAL", processedBy: "hr@example.com" };
    stubRunDetail(submitted);
    render(<RunDetail runId="run1" onBack={noop} canProcess canApprove onCancelDraft={noop} cancelling={null} onConfirmCancel={async () => {}} />, { wrapper: makeWrapper() });

    const approve = await screen.findByRole("button", { name: "Approve run" });
    expect((approve as HTMLButtonElement).disabled).toBe(true);
    expect(screen.getByText(/You prepared this run/)).not.toBeNull();
  });

  test("locked run explains why no action is available", async () => {
    setTenantSession("HR", ["payroll:read_all", "payroll:process", "payroll:approve"]);
    stubRunDetail({ ...draftRun, status: "LOCKED" });
    render(<RunDetail runId="run1" onBack={noop} canProcess canApprove onCancelDraft={noop} cancelling={null} onConfirmCancel={async () => {}} />, { wrapper: makeWrapper() });

    expect(await screen.findByText(/This run is locked/)).not.toBeNull();
  });
});

describe("RunVariancePanel", () => {
  test("renders run deltas and employee movements against the previous period", async () => {
    mockGet((url) => (url.includes("/variance") ? variance : { rows: [] }));
    render(<RunVariancePanel runId="run1" />, { wrapper: makeWrapper() });

    expect(await screen.findByText(/comparing with November 2026/)).not.toBeNull();
    expect(screen.getByText("Headcount")).not.toBeNull();
    expect(screen.getByText("New joiner")).not.toBeNull();
    expect(screen.getAllByText(/\+/).length).toBeGreaterThan(0);
  });
});

describe("PayrollApproveDialog", () => {
  test("negative-net employees need per-employee consent before approval", async () => {
    mockGet((url) => {
      if (url.includes("validation-report")) {
        return {
          runId: "run1",
          errorCount: 1,
          warningCount: 0,
          errors: [{
            employeeId: "e1",
            payslipId: "ps1",
            code: "NEGATIVE_NET",
            severity: "ERROR",
            message: "Net pay is negative (-500) for employee e1.",
          }],
          warnings: [],
          negativeNetEmployeeIds: ["e1"],
        };
      }
      return { rows: [] };
    });
    const employeeNameById = new Map([["e1", "Grace Hopper (E001)"]]);
    render(
      <PayrollApproveDialog
        run={draftRun}
        open
        onOpenChange={noop}
        employeeNameById={employeeNameById}
        busy={false}
        onConfirm={async () => {}}
      />,
      { wrapper: makeWrapper() },
    );

    const approve = await screen.findByRole("button", { name: "Approve run" });
    expect((approve as HTMLButtonElement).disabled).toBe(true);
    expect(await screen.findByText("Negative net pay needs consent")).not.toBeNull();

    const consent = await screen.findByRole("checkbox", { name: /Grace Hopper/ });
    fireEvent.click(consent);
    await waitFor(() => expect((approve as HTMLButtonElement).disabled).toBe(false));
  });
});
