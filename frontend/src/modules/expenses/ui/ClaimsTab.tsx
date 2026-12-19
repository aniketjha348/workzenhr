"use client";

// Expenses claims tab (one per scope) -- stats, filters, table and the
// claim dialogs. Issue #115 adds filter chips, the employee filter, bulk
// approve/reject for approvers and the finance payroll hand-off dialog.
import { useState } from "react";
import { Banknote, CheckCircle2, Clock, Plus, Receipt, X } from "lucide-react";
import { fmtDate, inr } from "@/shared/utils/format";
import { useTenantSession } from "@/modules/auth/services/session-store.client";
import { useEmployeeOptions } from "@/modules/employees/ui/use-employee-options";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { ReviewNoteDialog } from "@/components/shared/ReviewNoteDialog";
import { ApprovalProgress } from "@/modules/approvals/ui/ApprovalProgress";
import { StatCard } from "@/components/shared/StatCard";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { ClaimDetailDialog } from "./ClaimDetailDialog";
import { CATEGORY_OPTIONS, STATUS_OPTIONS, categoryLabel } from "./expenses-constants";
import { ReimburseDialog } from "./ReimburseDialog";
import { ReceiptPreview } from "./ReceiptPreview";
import { useClaimsTab } from "./use-claims-tab";
import { expenseRowKey } from "./use-expense-columns";

export function ClaimsTab({ scope, onNewClaim }: { scope: "mine" | "all"; onNewClaim?: () => void }) {
  const {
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
  } = useClaimsTab(scope);

  // Employee filter options are only needed on the workspace tab.
  const employeesQ = useEmployeeOptions({ enabled: scope === "all" });
  const employeeOptions = (employeesQ.data ?? []).map((e) => ({
    value: e.id,
    label: `${e.name} · ${e.employeeCode}`,
  }));
  const employeeLabel = employeeOptions.find((o) => o.value === employeeId)?.label ?? employeeId ?? "";
  const [bulkNote, setBulkNote] = useState("");
  const [confirmBulkReject, setConfirmBulkReject] = useState(false);
  const myEmployeeId = useTenantSession()?.user.employeeId ?? null;

  const selectedIds = [...selected];
  const canAttachReceipt = Boolean(
    viewing &&
      myEmployeeId &&
      viewing.employeeId === myEmployeeId &&
      ["DRAFT", "SUBMITTED", "REJECTED"].includes(viewing.status)
  );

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

      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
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
        {scope === "all" && (
          <FilterSelect
            label="Employee"
            value={employeeId ?? "ALL"}
            onChange={(v) => writeParams({ employeeId: v === "ALL" ? undefined : v, page: undefined })}
            options={employeeOptions}
            placeholder="All employees"
          />
        )}
      </div>

      {hasFilters && (
        <div className="flex flex-wrap items-center gap-2" aria-label="Active filters">
          {status !== "ALL" && (
            <FilterChip label={`Status: ${STATUS_OPTIONS.find((o) => o.value === status)?.label ?? status}`}
              onClear={() => writeParams({ status: undefined, page: undefined })} />
          )}
          {categoryActive && (
            <FilterChip label={`Category: ${categoryLabel(category)}`}
              onClear={() => writeParams({ category: undefined, page: undefined })} />
          )}
          {employeeId && (
            <FilterChip label={`Employee: ${employeeLabel}`}
              onClear={() => writeParams({ employeeId: undefined, page: undefined })} />
          )}
          <Button
            variant="ghost"
            size="sm"
            className="h-6 px-2 text-xs text-muted-foreground"
            onClick={() => writeParams({ status: undefined, category: undefined, employeeId: undefined, page: undefined })}
          >
            Clear all
          </Button>
        </div>
      )}

      {scope === "all" && canApprove && selectedIds.length > 0 && (
        <div className="flex flex-wrap items-center gap-2 rounded-lg border bg-muted/30 px-3 py-2">
          <span className="text-sm font-medium tabular-nums">{selectedIds.length} selected</span>
          <Input
            value={bulkNote}
            onChange={(e) => setBulkNote(e.target.value)}
            placeholder="Optional note shared with the decisions"
            className="h-8 max-w-xs"
            aria-label="Bulk decision note"
          />
          <Button
            size="sm"
            disabled={bulk.isPending}
            onClick={() =>
              bulk.mutate({ ids: selectedIds, action: "approve", reviewNote: bulkNote.trim() || undefined })
            }
          >
            Approve selected
          </Button>
          <Button
            size="sm"
            variant="outline"
            className="text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
            disabled={bulk.isPending}
            onClick={() => setConfirmBulkReject(true)}
          >
            Reject selected
          </Button>
          <Button size="sm" variant="ghost" disabled={bulk.isPending} onClick={() => setSelected(new Set())}>
            Clear
          </Button>
        </div>
      )}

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
          selection={
            scope === "all" && canApprove
              ? {
                  selected,
                  onChange: setSelected,
                  isRowSelectable: (c) => c.status === "SUBMITTED",
                  rowLabel: (c) => `Select ${c.title}`,
                }
              : undefined
          }
          emptyState={
            <EmptyState
              icon={Receipt}
              title={hasFilters ? "No claims match these filters" : scope === "all" ? "Nothing pending review" : "No claims yet"}
              description={
                hasFilters
                  ? "Try clearing the status, category or employee filter."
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

      <ClaimDetailDialog
        claim={viewing}
        open={Boolean(viewing)}
        onOpenChange={(o) => !o && setViewing(null)}
        canAttachReceipt={canAttachReceipt}
        onReceiptAttached={(updated) => {
          setViewing(updated);
          void list.refetch();
        }}
      />

      <ConfirmDialog
        open={confirmBulkReject}
        onOpenChange={setConfirmBulkReject}
        title={`Reject ${selectedIds.length} selected claim${selectedIds.length === 1 ? "" : "s"}?`}
        description={
          bulkNote.trim()
            ? `Shared note: "${bulkNote.trim()}". Each selected claim that can still be decided will be rejected.`
            : "Each selected claim that can still be decided will be rejected."
        }
        confirmLabel="Reject selected"
        destructive
        onConfirm={async () => {
          await bulk.mutateAsync({ ids: selectedIds, action: "reject", reviewNote: bulkNote.trim() || undefined });
        }}
      />

      <ConfirmDialog
        open={Boolean(deleting)}
        onOpenChange={(o) => !o && setDeleting(null)}
        title={`Delete draft "${deleting?.title ?? ""}"?`}
        description="Only draft claims can be deleted -- this cannot be undone."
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
              {review.claim.description && (
                <div className="rounded-md bg-muted/40 px-3 py-2 text-sm text-muted-foreground">
                  <p>{review.claim.description}</p>
                </div>
              )}
              <ReceiptPreview claim={review.claim} />
              <ApprovalProgress entityType="EXPENSE_CLAIM" entityId={review.claim.id} />
            </div>
          ) : undefined
        }
        optionalSuffix={review?.action === "reject" ? "" : " (optional)"}
        placeholderApprove="Optional note for the employee"
        placeholderReject="e.g. Receipt missing -- please resubmit"
        action={review?.action ?? "approve"}
        confirmLabel={review?.action === "reject" ? "Reject" : "Approve"}
        loading={act.isPending}
        noteRequired={review?.action === "reject"}
        onConfirm={(reviewNote) => review && act.mutate({ id: review.claim.id, action: review.action, reviewNote })}
      />

      <ReimburseDialog
        claim={reimbursing}
        open={Boolean(reimbursing)}
        onOpenChange={(o) => !o && setReimbursing(null)}
        loading={act.isPending}
        onConfirm={(decision) => {
          if (reimbursing) {
            act.mutate({
              id: reimbursing.id,
              action: "reimburse",
              includeInPayroll: decision.includeInPayroll,
              payrollMonth: decision.payrollMonth,
            });
          }
        }}
      />
    </div>
  );
}

function FilterChip({ label, onClear }: { label: string; onClear: () => void }) {
  return (
    <Badge variant="secondary" className="gap-1 pr-1 font-normal">
      {label}
      <button
        type="button"
        onClick={onClear}
        aria-label={`Clear ${label}`}
        className="rounded-sm p-0.5 hover:bg-muted-foreground/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
      >
        <X className="h-3 w-3" aria-hidden="true" />
      </button>
    </Badge>
  );
}
