import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { Tabs } from "@/components/ui/tabs";
import {
  Assets360Tab,
  Attendance360Tab,
  Expenses360Tab,
  Leave360Tab,
  Payslips360Tab,
} from "@/modules/employees/ui/EmployeeDetail360Tabs";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate, fmtTime, inr } from "@/shared/utils/format";
import { periodLabel } from "@/shared/utils/date-utils";

// Employee 360°: each tab queries its module's list endpoint narrowed by
// ?employeeId= and renders the per-employee rows.

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
});

function renderTab(value: string, node: ReactNode) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={qc}>
      <Tabs value={value}>{node}</Tabs>
    </QueryClientProvider>,
  );
}

function mockGet(urlPart: string, payload: unknown) {
  const spy = spyOn(api, "get").mockImplementation((async (url: string) => {
    if (url.includes(urlPart)) return payload;
    throw new Error(`unexpected GET ${url}`);
  }) as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

describe("Employee 360 tabs", () => {
  test("payslips tab narrows to the employee and renders period + net", async () => {
    const spy = mockGet("/api/v1/tenant/payroll/payslips", {
      rows: [
        {
          id: "ps-1",
          employeeId: "emp-1",
          employeeName: "Asha Rao",
          employeeCode: "E-101",
          workingDays: 22,
          paidDays: 22,
          gross: 60000,
          totalDeductions: 6000,
          net: 54000,
          runStatus: "PAID",
          periodMonth: 3,
          periodYear: 2026,
        },
      ],
      total: 1,
      page: 1,
      pageSize: 15,
    });

    renderTab("payslips", <Payslips360Tab employeeId="emp-1" />);

    expect(await screen.findByText(periodLabel(3, 2026))).not.toBeNull();
    expect(screen.getByText(inr(54000))).not.toBeNull();
    const calledUrl = String((spy.mock.calls[0] as unknown[])[0]);
    expect(calledUrl).toContain("employeeId=emp-1");
    expect(calledUrl).not.toContain("scope=mine");
  });

  test("attendance tab requests the employee's records and renders date + check-in", async () => {
    const spy = mockGet("/api/v1/tenant/attendance?", {
      rows: [
        {
          id: "att-1",
          employeeId: "emp-1",
          employeeName: "Asha Rao",
          employeeCode: "E-101",
          date: "2026-03-02",
          checkIn: "2026-03-02T09:05:00",
          checkOut: "2026-03-02T18:00:00",
          workedMinutes: 535,
          status: "PRESENT",
          lateMinutes: 0,
          overtimeMinutes: 0,
          correctionStatus: null,
          source: "WEB",
        },
      ],
      total: 1,
      page: 1,
      pageSize: 15,
    });

    renderTab("attendance", <Attendance360Tab employeeId="emp-1" />);

    expect(await screen.findByText(fmtDate("2026-03-02"))).not.toBeNull();
    expect(screen.getByText(fmtTime("2026-03-02T09:05:00"))).not.toBeNull();
    const calledUrl = String((spy.mock.calls[0] as unknown[])[0]);
    expect(calledUrl).toContain("employeeId=emp-1");
    expect(calledUrl).toContain("from=");
    expect(calledUrl).toContain("to=");
  });

  test("leave tab uses scope=all with the employee filter and renders the request", async () => {
    const spy = mockGet("/api/v1/tenant/leave/requests", {
      rows: [
        {
          id: "lr-1",
          employeeId: "emp-1",
          employeeName: "Asha Rao",
          employeeCode: "E-101",
          leaveTypeId: "lt-1",
          leaveTypeName: "Casual Leave",
          colorKey: "sky",
          startDate: "2026-03-10",
          endDate: "2026-03-11",
          days: 2,
          reason: "Family",
          status: "APPROVED",
          reviewerEmail: null,
          reviewNote: null,
          reviewedAt: null,
          createdAt: "2026-03-01T09:00:00",
        },
      ],
      total: 1,
      page: 1,
      pageSize: 15,
    });

    renderTab("leave", <Leave360Tab employeeId="emp-1" />);

    expect(await screen.findByText("Casual Leave")).not.toBeNull();
    expect(screen.getByText(fmtDate("2026-03-10"))).not.toBeNull();
    const calledUrl = String((spy.mock.calls[0] as unknown[])[0]);
    expect(calledUrl).toContain("scope=all");
    expect(calledUrl).toContain("employeeId=emp-1");
  });

  test("expenses tab narrows to the employee and renders the claim", async () => {
    const spy = mockGet("/api/v1/tenant/expenses", {
      rows: [
        {
          id: "ec-1",
          employeeId: "emp-1",
          employeeName: "Asha Rao",
          employeeCode: "E-101",
          title: "Client visit travel",
          category: "TRAVEL",
          expenseDate: "2026-03-05",
          amount: 2500,
          description: null,
          receiptName: null,
          status: "SUBMITTED",
          approverEmail: null,
          reviewNote: null,
          decidedAt: null,
          reimbursedAt: null,
          createdAt: "2026-03-05T10:00:00",
        },
      ],
      total: 1,
      page: 1,
      pageSize: 15,
    });

    renderTab("expenses", <Expenses360Tab employeeId="emp-1" />);

    expect(await screen.findByText("Client visit travel")).not.toBeNull();
    expect(screen.getByText(inr(2500))).not.toBeNull();
    const calledUrl = String((spy.mock.calls[0] as unknown[])[0]);
    expect(calledUrl).toContain("scope=all");
    expect(calledUrl).toContain("employeeId=emp-1");
  });

  test("assets tab narrows to the employee and renders the assigned asset", async () => {
    const spy = mockGet("/api/v1/tenant/assets", {
      rows: [
        {
          id: "asset-1",
          name: "MacBook Pro 14",
          category: "LAPTOP",
          serialNumber: "SN-001",
          make: "Apple",
          model: "M3",
          purchaseDate: null,
          value: 180000,
          status: "ASSIGNED",
          notes: null,
          assignedToEmployeeId: "emp-1",
          assignedToName: "Asha Rao",
          assignedAt: "2026-02-01T09:00:00",
          assignmentCount: 1,
        },
      ],
      total: 1,
      page: 1,
      pageSize: 15,
    });

    renderTab("assets", <Assets360Tab employeeId="emp-1" />);

    expect(await screen.findByText("MacBook Pro 14")).not.toBeNull();
    expect(screen.getByText("SN-001")).not.toBeNull();
    const calledUrl = String((spy.mock.calls[0] as unknown[])[0]);
    expect(calledUrl).toContain("employeeId=emp-1");
  });
});
