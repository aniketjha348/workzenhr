"use client";

// Expenses claims tab -- data/state for one scope ("mine" | "all").
// Split from ExpensesPage.tsx (behavior-preserving); issue #115 adds the
// employee filter, row selection with a bulk approve/reject, and the
// payroll hand-off fields on the reimbursement action.
import { useCallback, useMemo, useState } from "react";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { ExpenseClaimDTO } from "@/modules/expenses/types";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { navigate, useRoute } from "@/components/layout/router.client";
import { buildQueryString, useUrlInt, useUrlString } from "@/shared/utils/use-url-state.client";
import { EXPENSES_URL, type ExpenseListResponse, claimUrl } from "./expenses-constants";
import { EMPTY_EXPENSE_ROWS, useExpenseColumns } from "./use-expense-columns";

interface ScopeStats {
  pendingCount: number;
  pendingAmount: number;
  approvedAmount: number;
  reimbursedAmount: number;
}

export interface ReimburseDecision {
  includeInPayroll: boolean;
  payrollMonth?: string;
}

export function useClaimsTab(scope: "mine" | "all") {
  const permissions = usePermissions();
  const canRequest = hasPerm(permissions, "expenses:request");
  const canApprove = hasPerm(permissions, "expenses:approve");
  const qc = useQueryClient();

  // URL-backed (URL Batch 2): status/category/employee/page use the SAME
  // param names in both tabs, so filters carry across the mine/all switch
  // (only the active tab is mounted, reading the shared query). Filter
  // changes write ONE merged push (filter + page reset).
  const route = useRoute();
  const writeParams = useCallback(
    (patch: Record<string, string | undefined>, opts?: { replace?: boolean }) => {
      navigate(`${route.path}${buildQueryString(route.query, patch)}`, { replace: opts?.replace });
    },
    [route.path, route.query]
  );
  const [rawPage, setPage] = useUrlInt("page", 1);
  const page = Math.max(1, rawPage);
  const [status] = useUrlString("status", "ALL");
  const [category] = useUrlString("category", "ALL");
  const [employeeParam] = useUrlString("employeeId", "ALL");
  const employeeId = scope === "all" && employeeParam !== "ALL" ? employeeParam : undefined;

  // Deep link from the approvals inbox (`/app/expenses?claim=<id>`): load that
  // claim and open its detail dialog. The link may point at a claim outside the
  // current page/filters, so it is fetched directly rather than located in rows.
  const claimParam = route.query.claim ?? null;

  const [viewing, setViewing] = useState<ExpenseClaimDTO | null>(null);
  const [seededClaimId, setSeededClaimId] = useState<string | null>(null);
  const deepLinked = useQuery({
    queryKey: ["expenses", "claim", claimParam],
    queryFn: async () => {
      // The single-claim route wraps the DTO as { claim }; tolerate a bare DTO.
      const res = await api.get<ExpenseClaimDTO | { claim: ExpenseClaimDTO }>(
        `${EXPENSES_URL}/${encodeURIComponent(claimParam ?? "")}`
      );
      return (res && "claim" in (res as object) ? (res as { claim: ExpenseClaimDTO }).claim : res) as ExpenseClaimDTO;
    },
    enabled: Boolean(claimParam),
    retry: false,
  });
  if (deepLinked.data && deepLinked.data.id !== seededClaimId) {
    setSeededClaimId(deepLinked.data.id);
    setViewing(deepLinked.data);
  }
  const [deleting, setDeleting] = useState<ExpenseClaimDTO | null>(null);
  const [review, setReview] = useState<{ action: "approve" | "reject"; claim: ExpenseClaimDTO } | null>(null);
  const [reimbursing, setReimbursing] = useState<ExpenseClaimDTO | null>(null);
  const [selected, setSelected] = useState<Set<string>>(new Set());

  // Status filtering happens server-side; the API has no category parameter,
  // so while a category filter is active a wider page is fetched and narrowed
  // on the client (pagination is hidden for those results). The employee
  // filter is server-side for the workspace list.
  const categoryActive = category !== "ALL";
  const list = useQuery({
    queryKey: ["expenses", "list", scope, status, category, employeeId ?? "ALL", page],
    queryFn: () =>
      api.get<ExpenseListResponse>(
        claimUrl(scope, {
          status: status === "ALL" ? undefined : status,
          employeeId,
          page,
          pageSize: categoryActive ? 100 : 15,
        })
      ),
    placeholderData: keepPreviousData,
  });

  // Stat cards for the active scope -- exact server-side aggregates from the
  // API's `stats` payload (one pageSize=1 request; no client-side sums over
  // a truncated page).
  const stats = useQuery({
    queryKey: ["expenses", "stats", scope],
    queryFn: async (): Promise<ScopeStats> => {
      const res = await api.get<ExpenseListResponse>(claimUrl(scope, { pageSize: 1 }));
      const s = res.stats;
      return scope === "all"
        ? {
            pendingCount: s.allPending ?? 0,
            pendingAmount: s.allPendingAmount ?? 0,
            approvedAmount: s.allApprovedAmount ?? 0,
            reimbursedAmount: s.allReimbursedAmount ?? 0,
          }
        : {
            pendingCount: s.myPending,
            pendingAmount: s.myPendingAmount,
            approvedAmount: s.myApprovedAmount,
            reimbursedAmount: s.myReimbursedAmount,
          };
    },
  });
  const refetchStats = stats.refetch;
  const handleStatsRetry = useCallback(() => {
    void refetchStats();
  }, [refetchStats]);
  const refetchList = list.refetch;
  const handleListRetry = useCallback(() => {
    void refetchList();
  }, [refetchList]);

  function invalidate() {
    void qc.invalidateQueries({ queryKey: ["expenses"] });
  }

  // PATCH -- submit (owner DRAFT -> SUBMITTED), approve / reject (SUBMITTED
  // only) and reimburse (APPROVED only, with the finance payroll hand-off).
  const submitDraft = useMutation({
    mutationFn: (id: string) => api.patch(`${EXPENSES_URL}/${id}`, { action: "submit" }),
    onSuccess: () => {
      toast.success("Claim submitted for approval.");
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const act = useMutation({
    mutationFn: ({
      id,
      action,
      reviewNote,
      includeInPayroll,
      payrollMonth,
    }: {
      id: string;
      action: "approve" | "reject" | "reimburse";
      reviewNote?: string;
      includeInPayroll?: boolean;
      payrollMonth?: string;
    }) =>
      api.patch<ExpenseClaimDTO>(`${EXPENSES_URL}/${id}`, {
        action,
        reviewNote,
        includeInPayroll,
        payrollMonth,
      }),
    onSuccess: (data, vars) => {
      // An intermediate approval-chain decision keeps the claim SUBMITTED until
      // the last level signs off; say so instead of claiming it is approved.
      if (data?.pendingApproval) {
        toast.success(
          data.nextLevel ? `Approval recorded -- level ${data.nextLevel} is next.` : "Approval recorded -- moved to the next level."
        );
        setReview(null);
        invalidate();
        return;
      }
      toast.success(
        vars.action === "approve"
          ? "Claim approved."
          : vars.action === "reject"
            ? "Claim rejected."
            : vars.includeInPayroll
              ? `Claim reimbursed via payroll${vars.payrollMonth ? ` (${vars.payrollMonth})` : ""}.`
              : "Claim marked reimbursed."
      );
      setReview(null);
      setReimbursing(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  // Bulk approve/reject for the approver queue: one PATCH per claim so each
  // claim's approval chain and self-approval guard still apply; failures are
  // summarised instead of swallowed.
  const bulk = useMutation({
    mutationFn: async ({
      ids,
      action,
      reviewNote,
    }: {
      ids: string[];
      action: "approve" | "reject";
      reviewNote?: string;
    }) => {
      const results = await Promise.allSettled(
        ids.map((id) => api.patch(`${EXPENSES_URL}/${id}`, { action, reviewNote }))
      );
      const failed = results.filter((r) => r.status === "rejected").length;
      const firstFailure = results.find((r): r is PromiseRejectedResult => r.status === "rejected");
      return {
        total: ids.length,
        failed,
        firstError: firstFailure?.reason instanceof Error ? firstFailure.reason.message : undefined,
      };
    },
    onSuccess: ({ total, failed, firstError }, vars) => {
      const done = total - failed;
      if (failed === 0) {
        toast.success(`${total} claim${total === 1 ? "" : "s"} ${vars.action === "approve" ? "approved" : "rejected"}.`);
      } else {
        toast.warning(
          `${done} of ${total} claims updated; ${failed} failed${firstError ? ` (${firstError})` : ""}.`
        );
      }
      setSelected(new Set());
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  // DELETE -- owners may remove their own DRAFT claims.
  const remove = useMutation({
    mutationFn: (id: string) => api.del(`${EXPENSES_URL}/${id}`),
    onSuccess: () => {
      toast.success("Draft claim deleted.");
      setDeleting(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  // Dep audit for the columns below: the "mine" actions render reads
  // `submitDraft.isPending`, `submitDraft.variables` and calls
  // `submitDraft.mutate`, so the mutation OBJECT must not be the dep --
  // destructure its stable `mutate` fn plus the two primitive-ish values
  // (pending flag + pending id) and depend on those. `act` / `remove` are
  // not captured by any column render (dialogs only), so they are not deps.
  const submitMutate = submitDraft.mutate;
  const submitIsPending = submitDraft.isPending;
  const submitVariables = submitDraft.variables;

  const columns = useExpenseColumns({
    scope,
    canApprove,
    submitMutate,
    submitIsPending,
    submitVariables,
    setReview,
    setReimbursing,
    setViewing,
    setDeleting,
  });

  const handleRowClick = useCallback((c: ExpenseClaimDTO) => setViewing(c), [setViewing]);

  const rows = useMemo(() => {
    const allRows = list.data?.rows ?? EMPTY_EXPENSE_ROWS;
    return categoryActive ? allRows.filter((c) => c.category === category) : allRows;
  }, [list.data, categoryActive, category]);
  const hasFilters = status !== "ALL" || categoryActive || Boolean(employeeId);
  const s = stats.data;

  return {
    canRequest,
    canApprove,
    page,
    setPage,
    status,
    category,
    categoryActive,
    employeeId,
    writeParams,
    viewing,
    setViewing,
    deleting,
    setDeleting,
    review,
    setReview,
    reimbursing,
    setReimbursing,
    selected,
    setSelected,
    list,
    stats,
    s,
    rows,
    hasFilters,
    columns,
    handleRowClick,
    handleStatsRetry,
    handleListRetry,
    act,
    bulk,
    remove,
  };
}
