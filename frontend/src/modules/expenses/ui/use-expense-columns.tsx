"use client";

// Expenses claims tab — memoized table columns. Split from
// ExpensesPage.tsx (behavior-preserving).
import { useMemo, type Dispatch, type SetStateAction } from "react";
import { Banknote, Check, Paperclip, Send, Trash2, X } from "lucide-react";
import type { ExpenseClaimDTO } from "@/modules/expenses/types";
import { fmtDate, inr } from "@/shared/utils/format";
import type { Column } from "@/components/shared/DataTable";
import { MutButton } from "@/components/shared/MutButton";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Button } from "@/components/ui/button";
import { categoryLabel } from "./expenses-constants";
import { ClaimStageBadge } from "./ClaimTimeline";

// Tier A: the employee column captures nothing from any component.
const EMPLOYEE_COLUMN: Column<ExpenseClaimDTO> = {
  key: "employee",
  header: "Employee",
  render: (c) => (
    <div className="flex items-center gap-2.5">
      <UserAvatar name={c.employeeName} className="h-7 w-7" />
      <div className="min-w-0">
        <p className="truncate font-medium">{c.employeeName}</p>
        <p className="text-xs text-muted-foreground">{c.employeeCode}</p>
      </div>
    </div>
  ),
};

export const EMPTY_EXPENSE_ROWS: ExpenseClaimDTO[] = [];
export const expenseRowKey = (c: ExpenseClaimDTO) => c.id;

export function useExpenseColumns({
  scope,
  canApprove,
  submitMutate,
  submitIsPending,
  submitVariables,
  setReview,
  setReimbursing,
  setViewing,
  setDeleting,
}: {
  scope: "mine" | "all";
  canApprove: boolean;
  submitMutate: (id: string) => void;
  submitIsPending: boolean;
  submitVariables: string | undefined;
  setReview: Dispatch<SetStateAction<{ action: "approve" | "reject"; claim: ExpenseClaimDTO } | null>>;
  setReimbursing: Dispatch<SetStateAction<ExpenseClaimDTO | null>>;
  setViewing: Dispatch<SetStateAction<ExpenseClaimDTO | null>>;
  setDeleting: Dispatch<SetStateAction<ExpenseClaimDTO | null>>;
}) {
  // Tier C: the employee column and the actions branch both key off the
  // `scope` primitive, the "all" actions are gated on the `canApprove`
  // permission primitive, and the "mine" actions read the destructured
  // submit-mutation pieces above. The four setters are stable.
  const columns = useMemo<Column<ExpenseClaimDTO>[]>(
    () => {
      const actionsColumn: Column<ExpenseClaimDTO> =
        scope === "all"
          ? {
              key: "actions",
              header: "",
              className: "text-right",
              render: (c) => (
                <div className="flex justify-end gap-2" onClick={(e) => e.stopPropagation()}>
                  {canApprove && c.status === "SUBMITTED" ? (
                    <>
                      <Button size="sm" onClick={() => setReview({ action: "approve", claim: c })}>
                        <Check className="mr-1 h-3.5 w-3.5" /> Approve
                      </Button>
                      <Button
                        size="sm"
                        variant="outline"
                        className="text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
                        onClick={() => setReview({ action: "reject", claim: c })}
                      >
                        <X className="mr-1 h-3.5 w-3.5" /> Reject
                      </Button>
                    </>
                  ) : canApprove && c.status === "APPROVED" ? (
                    <Button variant="outline" size="sm" onClick={() => setReimbursing(c)}>
                      <Banknote className="mr-1 h-3.5 w-3.5" /> Mark reimbursed
                    </Button>
                  ) : (
                    <Button variant="ghost" size="sm" onClick={() => setViewing(c)}>
                      View
                    </Button>
                  )}
                </div>
              ),
            }
          : {
              key: "actions",
              header: "",
              className: "text-right",
              render: (c) =>
                c.status === "DRAFT" ? (
                  <div className="flex justify-end gap-2" onClick={(e) => e.stopPropagation()}>
                    <MutButton
                      size="sm"
                      loading={submitIsPending && submitVariables === c.id}
                      onClick={() => submitMutate(c.id)}
                    >
                      <Send className="mr-1 h-3.5 w-3.5" /> Submit
                    </MutButton>
                    <Button
                      variant="outline"
                      size="sm"
                      className="text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
                      onClick={() => setDeleting(c)}
                    >
                      <Trash2 className="mr-1 h-3.5 w-3.5" /> Delete
                    </Button>
                  </div>
                ) : (
                  <Button variant="ghost" size="sm" onClick={() => setViewing(c)}>
                    View
                  </Button>
                ),
            };
      return [
        ...(scope === "all" ? [EMPLOYEE_COLUMN] : []),
        {
          key: "claim",
          header: "Claim",
          render: (c) => (
            <div className="min-w-0 max-w-56">
              <p className="flex items-center gap-1 truncate font-medium">
                {c.title}
                {c.hasReceipt && <Paperclip className="h-3 w-3 shrink-0 text-muted-foreground" aria-label="Receipt attached" />}
              </p>
              <p className="text-xs text-muted-foreground">{fmtDate(c.expenseDate)}</p>
            </div>
          ),
        },
        { key: "category", header: "Category", render: (c) => categoryLabel(c.category) },
        {
          key: "description",
          header: "Description",
          render: (c) =>
            c.description ? (
              <span className="line-clamp-1 max-w-48 text-muted-foreground">{c.description}</span>
            ) : (
              <span className="text-muted-foreground">—</span>
            ),
        },
        { key: "amount", header: "Amount", className: "text-right", render: (c) => <span className="tabular-nums">{inr(c.amount, { decimals: 2 })}</span> },
        {
          key: "status",
          header: "Status",
          render: (c) => (
            <div className="space-y-1">
              <StatusBadge value={c.status} />
              <ClaimStageBadge claim={c} />
            </div>
          ),
        },
        {
          key: "reviewNote",
          header: "Reviewer note",
          render: (c) =>
            c.reviewNote || c.approverEmail ? (
              <div className="min-w-0 max-w-44">
                <p className="line-clamp-1 text-muted-foreground">{c.reviewNote ?? "—"}</p>
                {c.approverEmail && <p className="truncate text-xs text-muted-foreground">{c.approverEmail}</p>}
              </div>
            ) : (
              <span className="text-muted-foreground">—</span>
            ),
        },
        actionsColumn,
      ];
    },
    [scope, canApprove, submitMutate, submitIsPending, submitVariables, setReview, setReimbursing, setViewing, setDeleting],
  );

  return columns;
}
