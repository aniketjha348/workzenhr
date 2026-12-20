"use client";

// Expenses page -- expense claims & reimbursements. Anyone holding
// expenses:request can file claims ("My claims"); expenses:read_all holders
// additionally see every claim in the workspace ("All claims") and, with
// expenses:approve, move them through the workflow:
// DRAFT -> SUBMITTED -> APPROVED / REJECTED -> REIMBURSED.
// expenses:approve also unlocks the policy tab (per-category limits and the
// receipt-mandatory toggle).
//
// Issue #115: filing is a wizard (details -> receipt -> review) and the
// create mutation is orchestrated as draft -> receipt upload -> submit, so a
// mandatory receipt can be attached before the submit gate runs.

import { useCallback, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus, Receipt } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { buildQueryString, useUrlString } from "@/shared/utils/use-url-state.client";
import { navigate, useRoute } from "@/components/layout/router.client";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { Button } from "@/components/ui/button";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import type { ExpenseClaimDTO } from "@/modules/expenses/types";
import { EXPENSES_URL } from "./expenses-constants";
import { ClaimsTab } from "./ClaimsTab";
import { ExpensePoliciesTab } from "./ExpensePoliciesTab";
import { NewClaimDialog, type ClaimForm } from "./NewClaimDialog";

export default function ExpensesPage() {
  const permissions = usePermissions();
  const canRequest = hasPerm(permissions, "expenses:request");
  const readAll = hasPerm(permissions, "expenses:read_all");
  // Approvers without read_all (DEPT_MANAGER) still need the queue tab --
  // the API scopes them to submitted-onwards claims only.
  const canApprove = hasPerm(permissions, "expenses:approve");

  // URL-backed tab (URL Batch 2): ?scope=all is stripped back to the
  // perm-aware default (mine when the user can request, else all). A seeded
  // scope the user cannot see clamps to that default WITHOUT write-back.
  // ?scope=policies is only honoured for approvers (policy administrators).
  const [scopeParam, setScopeParam] = useUrlString("scope", canRequest ? "mine" : "all");
  const policiesTab = scopeParam === "policies" && canApprove;
  const scope: "mine" | "all" =
    scopeParam === "all" && (readAll || canApprove) ? "all" : canRequest ? "mine" : "all";

  const qc = useQueryClient();
  const route = useRoute();
  const [claimOpen, setClaimOpen] = useState(false);
  // Deep link from the ESS quick action: ?action=new opens the new-claim dialog.
  const actionParam = route.query.action;
  const effectiveClaimOpen = claimOpen || (canRequest && actionParam === "new");
  const handleClaimOpenChange = useCallback(
    (next: boolean) => {
      setClaimOpen(next);
      if (!next && actionParam === "new") {
        navigate(`${route.path}${buildQueryString(route.query, { action: undefined })}`, { replace: true });
      }
    },
    [actionParam, route.path, route.query]
  );

  const create = useMutation({
    mutationFn: async (form: ClaimForm) => {
      // Always create the draft first: the receipt endpoint is claim-scoped,
      // and a mandatory receipt must be attached before the submit gate.
      const created = await api.post<{ claim: ExpenseClaimDTO }>(EXPENSES_URL, {
        title: form.title.trim(),
        category: form.category,
        expenseDate: form.expenseDate,
        amount: Number(form.amount),
        description: form.description.trim() || null,
        receiptName: form.receiptName.trim() || null,
        submit: false,
      });
      const claim = created?.claim ?? (created as unknown as ExpenseClaimDTO);
      if (form.receiptFile) {
        try {
          const fd = new FormData();
          fd.append("file", form.receiptFile);
          await api.postForm(`${EXPENSES_URL}/${claim.id}/receipt`, fd);
        } catch (err) {
          throw new Error(
            `Draft saved, but the receipt upload failed: ${err instanceof Error ? err.message : "unknown error"}`
          );
        }
      }
      if (form.submit) {
        try {
          await api.patch(`${EXPENSES_URL}/${claim.id}`, { action: "submit" });
        } catch (err) {
          throw new Error(
            `Draft saved, but submitting failed: ${err instanceof Error ? err.message : "unknown error"}`
          );
        }
      }
      return claim;
    },
    onSuccess: (_claim, form) => {
      toast.success(form.submit ? "Claim submitted for approval." : "Draft claim saved.");
      handleClaimOpenChange(false);
      void qc.invalidateQueries({ queryKey: ["expenses"] });
    },
    onError: (err: Error) => {
      toast.error(err.message);
      void qc.invalidateQueries({ queryKey: ["expenses"] });
    },
  });

  // The list endpoint requires expenses:request / read_all / approve.
  if (!canRequest && !readAll && !canApprove) {
    return (
      <>
        <PageHeader icon={Receipt} animate title="Expenses" description="Claims & reimbursements." />
        <RestrictedState what="view expense claims" />
      </>
    );
  }

  return (
    <>
      <PageHeader
        icon={Receipt}
        title="Expenses"
        description="Claims & reimbursements."
        actions={
          canRequest && (
            <Button onClick={() => handleClaimOpenChange(true)}>
              <Plus className="mr-1.5 h-4 w-4" aria-hidden="true" /> New claim
            </Button>
          )
        }
      />
      <Tabs value={policiesTab ? "policies" : scope} onValueChange={(v) => setScopeParam(v)}>
        <TabsList aria-label="Expenses views" className="h-auto flex-wrap">
          {canRequest && <TabsTrigger value="mine">My claims</TabsTrigger>}
          {(readAll || canApprove) && <TabsTrigger value="all">All claims</TabsTrigger>}
          {canApprove && <TabsTrigger value="policies">Policies</TabsTrigger>}
        </TabsList>
        {canRequest && (
          <TabsContent value="mine" className="mt-4">
            <ClaimsTab scope="mine" onNewClaim={() => handleClaimOpenChange(true)} />
          </TabsContent>
        )}
        {(readAll || canApprove) && (
          <TabsContent value="all" className="mt-4">
            <ClaimsTab scope="all" />
          </TabsContent>
        )}
        {canApprove && (
          <TabsContent value="policies" className="mt-4">
            <ExpensePoliciesTab />
          </TabsContent>
        )}
      </Tabs>

      <NewClaimDialog
        open={effectiveClaimOpen}
        onOpenChange={handleClaimOpenChange}
        loading={create.isPending}
        onSave={(form) => create.mutate(form)}
      />
    </>
  );
}
