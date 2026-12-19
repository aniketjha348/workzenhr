"use client";

// Expenses claims tab (one per scope) — stats, filters, table and the
// claim dialogs. Split from ExpensesPage.tsx (behavior-preserving); the
// tab's queries/mutations/state live in `useClaimsTab`.
import { Banknote, CheckCircle2, Clock, Plus, Receipt } from "lucide-react";
import { fmtDate, inr } from "@/shared/utils/format";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { ReviewNoteDialog } from "@/components/shared/ReviewNoteDialog";
import { ApprovalProgress } from "@/modules/approvals/ui/ApprovalProgress";
import { StatCard } from "@/components/shared/StatCard";
import { Button } from "@/components/ui/button";
import { ClaimDetailDialog } from "./ClaimDetailDialog";
import { CATEGORY_OPTIONS, STATUS_OPTIONS, categoryLabel } from "./expenses-constants";
import { useClaimsTab } from "./use-claims-tab";
import { expenseRowKey } from "./use-expense-columns";

export function ClaimsTab({ scope, onNewClaim }: { scope: "mine" | "all"; onNewClaim?: () => void }) {
  const {
    canRequest,
    page,
    setPage,
    status,
    category,
    categoryActive,
    writeParams,
    viewing,
    setViewing,
    deleting,
    setDeleting,
    review,
    setReview,
    reimbursing,
    setReimbursing,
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
    remove,
  } = useClaimsTab(scope);

  return (
    <div className="space-y-6">
      {stats.isError ? (
        <InlineErrorMessage message={stats.error.message} error={stats.error} onRetry={handleStatsRetry} />
      ) : !s ? (
        <KpiSkeleton count={3} />
      ) : (
        <div className="grid gap-4 sm:grid-cols-3">
          <StatCard
            label="Pending"
            value={s.pendingCount}
            hint={`${inr(s.pendingAmount, { decimals: 2 })} ${scope === "all" ? "awaiting review" : "awaiting approval"}`}
            icon={Clock}
            iconClassName="text-warning dark:text-warning"
          />
          <StatCard
            label="Approved"
            value={inr(s.approvedAmount, { decimals: 2 })}
            hint="Approved, awaiting reimbursement"
            icon={CheckCircle2}
            iconClassName="text-success dark:text-success"
          />
          <StatCard
            label="Reimbursed"
            value={inr(s.reimbursedAmount, { decimals: 2 })}
            hint={scope === "all" ? "Paid out across the workspace" : "Settled to you"}
            icon={Banknote}
            iconClassName="text-info dark:text-info"
          />
        </div>
      )}

      <div className="grid gap-3 sm:grid-cols-2">
        <FilterSelect
          label="Status"
          value={status}
          onChange={(v) => writeParams({ status: v === "ALL" ? undefined : v, page: undefined })}
          options={STATUS_OPTIONS}
          placeholder="All statuses"
        />
        <FilterSelect
          label="Category"
          value={category}
          onChange={(v) => writeParams({ category: v === "ALL" ? undefined : v, page: undefined })}
          options={CATEGORY_OPTIONS}
          placeholder="All categories"
        />
      </div>

      {list.isError ? (
        <InlineErrorMessage message={list.error.message} error={list.error} onRetry={handleListRetry} />
      ) : (
        <DataTable
          columns={columns}
          rows={rows}
          loading={list.isLoading}
          rowKey={expenseRowKey}
          onRowClick={handleRowClick}
          page={categoryActive ? undefined : page}
          total={categoryActive ? undefined : list.data?.total}
          pageSize={15}
          onPageChange={categoryActive ? undefined : setPage}
          compact
          emptyState={
            <EmptyState
              icon={Receipt}
              title={hasFilters ? "No claims match these filters" : scope === "all" ? "Nothing pending review" : "No claims yet"}
              description={
                hasFilters
                  ? "Try clearing the status or category filter."
                  : scope === "all"
                    ? "Expense claims submitted across the workspace appear here."
                    : "File an out-of-pocket expense to get it approved and reimbursed."
              }
              action={
                scope === "mine" && !hasFilters && canRequest && onNewClaim ? (
                  <Button onClick={onNewClaim}>
                    <Plus className="mr-1.5 h-4 w-4" /> New claim
                  </Button>
                ) : undefined
              }
            />
          }
        />
      )}

      <ClaimDetailDialog claim={viewing} open={Boolean(viewing)} onOpenChange={(o) => !o && setViewing(null)} />

      <ConfirmDialog
        open={Boolean(deleting)}
        onOpenChange={(o) => !o && setDeleting(null)}
        title={`Delete draft "${deleting?.title ?? ""}"?`}
        description="Only draft claims can be deleted — this cannot be undone."
        confirmLabel="Delete draft"
        destructive
        onConfirm={async () => {
          if (deleting) await remove.mutateAsync(deleting.id);
        }}
      />

      {/* Kit ReviewNoteDialog (dedupe of the former local clone): always-
          mounted with open={Boolean(review)}; the kit mounts its note form
          only while open, so reopening starts with a fresh note. Success
          closes via the act mutation's onSuccess setReview(null) above
          (direct bypass of the kit's loading guard, unchanged). */}
      <ReviewNoteDialog
        open={Boolean(review)}
        onOpenChange={(o) => !o && setReview(null)}
        title={review?.action === "approve" ? "Approve claim" : "Reject claim"}
        description={
          review
            ? `${review.claim.employeeName} · ${categoryLabel(review.claim.category)} · ${fmtDate(review.claim.expenseDate)} · ${inr(review.claim.amount, { decimals: 2 })}`
            : undefined
        }
        extra={
          review ? (
            <div className="space-y-2">
              {(review.claim.description || review.claim.receiptName) && (
                <div className="rounded-md bg-muted/40 px-3 py-2 text-sm text-muted-foreground">
                  {review.claim.description && <p>{review.claim.description}</p>}
                  {review.claim.receiptName && <p className="mt-1 text-xs">Receipt: {review.claim.receiptName}</p>}
                </div>
              )}
              <ApprovalProgress entityType="EXPENSE_CLAIM" entityId={review.claim.id} />
            </div>
          ) : undefined
        }
        optionalSuffix={review?.action === "reject" ? "" : " (optional)"}
        placeholderApprove="Optional note for the employee"
        placeholderReject="e.g. Receipt missing — please resubmit"
        action={review?.action ?? "approve"}
        confirmLabel={review?.action === "reject" ? "Reject" : "Approve"}
        loading={act.isPending}
        noteRequired={review?.action === "reject"}
        onConfirm={(reviewNote) => review && act.mutate({ id: review.claim.id, action: review.action, reviewNote })}
      />

      <ConfirmDialog
        open={Boolean(reimbursing)}
        onOpenChange={(o) => !o && setReimbursing(null)}
        title={`Mark "${reimbursing?.title ?? ""}" reimbursed?`}
        description={`Records that ${inr(reimbursing?.amount ?? 0, { decimals: 2 })} was paid back to ${reimbursing?.employeeName ?? "the employee"}.`}
        confirmLabel="Mark reimbursed"
        onConfirm={async () => {
          if (reimbursing) await act.mutateAsync({ id: reimbursing.id, action: "reimburse" });
        }}
      />
    </div>
  );
}
