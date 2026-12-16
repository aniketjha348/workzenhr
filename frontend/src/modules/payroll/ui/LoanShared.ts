// Loans - shared types and constants. Split from LoansTab.tsx
// (behavior-preserving): form shape, stable fallbacks and option lists.

import type { EmployeeLoanDTO } from "@/modules/payroll/types";

export const PAGE_SIZE = 25;
export const EMPTY_LOANS: EmployeeLoanDTO[] = [];
export const loanRowKey = (l: EmployeeLoanDTO) => l.id;
export const STATUS_OPTIONS = ["ALL", "PENDING_APPROVAL", "ACTIVE", "CLOSED", "CANCELLED"] as const;
export const KIND_OPTIONS = ["LOAN", "ADVANCE"] as const;

export type LoanForm = {
  employeeId: string;
  kind: "LOAN" | "ADVANCE";
  principal: string;
  interestRate: string;
  tenureMonths: string;
  emiAmount: string;
  startDate: string;
  reason: string;
};

export const emptyForm = (): LoanForm => ({
  employeeId: "",
  kind: "LOAN",
  principal: "",
  interestRate: "0",
  tenureMonths: "12",
  emiAmount: "",
  startDate: "",
  reason: "",
});
