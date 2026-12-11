// Expenses module DTOs (split from `@/lib/types` per plan §6 — the
// `Expenses` section moves here verbatim; `@/lib/types` is not edited in
// this wave and its copies are deleted when the types split lands in W23).

export interface ExpenseClaimDTO {
  id: string;
  employeeId: string;
  employeeName: string;
  employeeCode: string;
  title: string;
  category: string;
  expenseDate: string;
  amount: number;
  description: string | null;
  receiptName: string | null;
  status: string; // DRAFT | SUBMITTED | APPROVED | REJECTED | REIMBURSED
  approverEmail: string | null;
  reviewNote: string | null;
  decidedAt: string | null;
  reimbursedAt: string | null;
  createdAt: string;
}

export interface ExpenseStats {
  myPending: number;
  myPendingAmount: number;
  myApprovedAmount: number;
  myReimbursedAmount: number;
  allPending?: number;
  allPendingAmount?: number;
  allApprovedAmount?: number;
  allSubmittedCount?: number;
  allReimbursedAmount?: number;
}
