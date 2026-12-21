"use client";

// Loans - list table columns. Split from LoansTab.tsx
// (behavior-preserving).
import type { Dispatch, SetStateAction } from "react";
import type { Column } from "@/components/shared/DataTable";
import type { EmployeeLoanDTO } from "@/modules/payroll/types";
import { inr } from "@/shared/utils/format";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";

export function buildLoanColumns(
  setDetailId: Dispatch<SetStateAction<string | null>>
): Column<EmployeeLoanDTO>[] {
  return [
    {
      key: "employee",
      header: "Employee",
      render: (l) => (
        <div className="flex items-center gap-2.5">
          <UserAvatar name={l.employeeName} className="h-7 w-7" />
          <div>
            <p className="font-medium">{l.employeeName}</p>
            <p className="text-xs text-muted-foreground">{l.employeeCode}</p>
          </div>
        </div>
      ),
    },
    { key: "kind", header: "Type", render: (l) => <span className="text-xs font-medium">{l.kind}</span> },
    { key: "principal", header: "Principal", render: (l) => <span className="tabular-nums">{inr(l.principal)}</span> },
    { key: "emi", header: "EMI", render: (l) => <span className="tabular-nums">{inr(l.emiAmount)}</span> },
    {
      key: "outstanding",
      header: "Outstanding",
      render: (l) => <span className="tabular-nums">{inr(l.outstandingPrincipal)}</span>,
    },
    { key: "tenure", header: "Tenure", render: (l) => <span className="text-xs">{l.tenureMonths} mo</span> },
    { key: "status", header: "Status", render: (l) => <StatusBadge value={l.status} /> },
    {
      key: "view",
      header: "",
      className: "w-16 text-right",
      render: (l) => (
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            setDetailId(l.id);
          }}
          className="rounded-md text-xs font-medium text-primary-strong hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-1"
        >
          View
        </button>
      ),
    },
  ];
}
