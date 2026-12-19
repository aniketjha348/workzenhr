// Expenses constants & helpers (claim URL, category/status options).
// Split from ExpensesPage.tsx (behavior-preserving).
import type { ListResponse } from "@/shared/types/common.types";
import type { ExpenseClaimDTO, ExpenseStats } from "@/modules/expenses/types";
import { statusLabel } from "@/shared/utils/format";

export const EXPENSES_URL = "/api/v1/tenant/expenses";

/** Per-category limits + receipt-mandatory policy (issue #115). */
export const EXPENSE_POLICIES_URL = `${EXPENSES_URL}/policies`;

// Mirrors EXPENSE_CATEGORIES in /api/v1/tenant/expenses/route.ts.
export const EXPENSE_CATEGORIES = ["TRAVEL", "LOCAL_TRAVEL", "FOOD", "STATIONERY", "TRAINING", "TEAM", "OTHER"] as const;

export const CATEGORY_LABELS: Record<string, string> = {
  TRAVEL: "Travel",
  LOCAL_TRAVEL: "Local travel",
  FOOD: "Food",
  STATIONERY: "Stationery",
  TRAINING: "Training",
  TEAM: "Team",
  OTHER: "Other",
};

export const CATEGORY_OPTIONS = EXPENSE_CATEGORIES.map((c) => ({ value: c, label: CATEGORY_LABELS[c] }));

export const STATUS_OPTIONS = [
  { value: "DRAFT", label: "Draft" },
  { value: "SUBMITTED", label: "Submitted" },
  { value: "APPROVED", label: "Approved" },
  { value: "REJECTED", label: "Rejected" },
  { value: "REIMBURSED", label: "Reimbursed" },
];

export type ExpenseListResponse = ListResponse<ExpenseClaimDTO> & { stats: ExpenseStats };

export function claimUrl(
  scope: "mine" | "all",
  opts: { status?: string; employeeId?: string; page?: number; pageSize?: number } = {}
) {
  const q = new URLSearchParams({ scope, page: String(opts.page ?? 1), pageSize: String(opts.pageSize ?? 15) });
  if (opts.status) q.set("status", opts.status);
  if (opts.employeeId) q.set("employeeId", opts.employeeId);
  return `${EXPENSES_URL}?${q.toString()}`;
}

export function categoryLabel(value: string): string {
  return CATEGORY_LABELS[value] ?? statusLabel(value);
}
