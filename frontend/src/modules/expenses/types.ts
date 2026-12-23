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
  /** Set only on an action response that recorded an intermediate chain decision. */
  pendingApproval?: boolean | null;
  /** Level still owed a decision when the claim stayed SUBMITTED. */
  nextLevel?: number | null;
  /** First entry into the workflow (issue #115 timeline). */
  submittedAt?: string | null;
  /** True when a receipt file is stored (receiptName alone may be typed text). */
  hasReceipt?: boolean;
  /** Sniffed media type of the stored receipt (PDF/PNG/JPEG/WebP). */
  receiptMime?: string | null;
  receiptSize?: number | null;
  /** @deprecated Historical only: payroll never consumed this flag and the reimburse action now rejects it. */
  includeInPayroll?: boolean;
  /** @deprecated Historical only (YYYY-MM); no longer written by the reimburse action. */
  payrollMonth?: string | null;
}

/** Per-category reimbursement policy (tenant-wide; grade scoping not modelled yet). */
export interface ExpensePolicyDTO {
  category: string;
  monthlyLimit: number | null;
  annualLimit: number | null;
  receiptRequired: boolean;
  /** False when the category has no stored row (limits unset, receipt optional). */
  configured: boolean;
}

/** Entry-time policy facts for a prospective claim. */
export interface ExpensePolicyCheckDTO {
  category: string;
  amount: number;
  monthlyLimit: number | null;
  monthlySpent: number;
  annualLimit: number | null;
  annualSpent: number;
  receiptRequired: boolean;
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
