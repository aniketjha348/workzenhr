"use client";

// Performance — Reviews tab, split from PerformancePage.tsx.
import { useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Plus, Star } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { fmtDate, statusLabel } from "@/shared/utils/format";
import type { ListResponse } from "@/shared/types/common.types";
import type { PerformanceReviewDTO } from "@/modules/performance/types";
import { DataTable, type Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Segmented } from "@/components/shared/SegmentedTabs";
import { useUrlInt, useUrlString, useWriteUrlParams } from "@/shared/utils/use-url-state.client";
import { Button } from "@/components/ui/button";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { REVIEW_STATUSES } from "./performance-constants";
import { ReviewDialog } from "./ReviewDialog";
import { CreateReviewDialog } from "./CreateReviewDialog";
// Stable empties/keys for the ReviewsTab DataTable: fresh literals would
// defeat memoization on every render (same pattern as the other stabilized
// tables).
const EMPTY_REVIEW_ROWS: PerformanceReviewDTO[] = [];
function reviewRowKey(r: PerformanceReviewDTO): string {
  return r.id;
}
export function ReviewsTab() {
  const permissions = usePermissions();
  const canWrite = hasPerm(permissions, "performance:write");
  const canReadAll = hasPerm(permissions, "performance:read_all");
  const canManageCycles = hasPerm(permissions, "performance:manage_cycles");

  const scopeOptions = useMemo(() => {
    const opts = [{ value: "mine", label: "My reviews" }];
    if (canWrite) opts.push({ value: "pending", label: "Reviews I write" });
    if (canReadAll) opts.push({ value: "all", label: "All" });
    return opts;
  }, [canWrite, canReadAll]);

  // URL-backed (Batch 4): ?scope= / ?status= / ?page=, defaults stripped
  // (mine / ALL / 1). Only ReviewsTab consumes these params — GoalsTab
  // keeps its scope/quarter local and has no pagination, CyclesTab has no
  // filters — so there is no cross-tab param collision. `scope` seeds the
  // perm-aware effectiveScope clamp below (garbage narrows to "mine" via
  // scopeOptions); `status` narrows to ALL | REVIEW_STATUSES here so a
  // garbage value never reaches the API; `page` clamps to >= 1.
  const [scope] = useUrlString("scope", "mine");
  const [statusParam] = useUrlString("status", "ALL");
  const statusFilter =
    statusParam === "ALL" || (REVIEW_STATUSES as readonly string[]).includes(statusParam) ? statusParam : "ALL";
  const [rawPage, setPage] = useUrlInt("page", 1);
  const page = Math.max(1, rawPage);
  const writeParams = useWriteUrlParams();
  const [selected, setSelected] = useState<PerformanceReviewDTO | null>(null);
  const [createOpen, setCreateOpen] = useState(false);

  const effectiveScope = scopeOptions.some((o) => o.value === scope) ? scope : "mine";

  const reviewsQ = useQuery({
    queryKey: ["performance-reviews", effectiveScope, statusFilter, page],
    queryFn: () =>
      api.get<ListResponse<PerformanceReviewDTO>>(
        `/api/v1/tenant/performance/reviews?scope=${effectiveScope}&page=${page}&pageSize=15${
          statusFilter !== "ALL" ? `&status=${statusFilter}` : ""
        }`
      ),
  });

  const reviewRows = useMemo(() => reviewsQ.data?.rows ?? EMPTY_REVIEW_ROWS, [reviewsQ.data]);

  // Columns capture only module-level helpers (fmtDate, statusLabel, …) and
  // their render props, so an empty dep list is correct.
  const columns = useMemo<Column<PerformanceReviewDTO>[]>(
    () => [
      {
        key: "employee",
        header: "Employee",
        render: (r) => (
          <div className="flex items-center gap-2.5">
            <UserAvatar name={r.employeeName} />
            <div className="min-w-0">
              <p className="truncate text-sm font-medium">{r.employeeName}</p>
              <p className="text-xs text-muted-foreground">{r.employeeCode}</p>
            </div>
          </div>
        ),
      },
      { key: "cycle", header: "Cycle", render: (r) => <span className="text-sm">{r.cycleName}</span> },
      {
        key: "period",
        header: "Period",
        render: (r) => (
          <span className="text-xs text-muted-foreground">
            {fmtDate(r.periodStart)} – {fmtDate(r.periodEnd)}
          </span>
        ),
      },
      {
        key: "reviewer",
        header: "Reviewer",
        render: (r) => r.reviewerName ?? <span className="text-muted-foreground">Unassigned</span>,
      },
      { key: "due", header: "Due", render: (r) => <span className="text-xs">{fmtDate(r.dueDate)}</span> },
      { key: "status", header: "Status", render: (r) => <StatusBadge value={r.status} /> },
      {
        key: "rating",
        header: "Overall",
        render: (r) =>
          r.overallRating != null ? (
            <span className="inline-flex items-center gap-1 text-sm font-medium">
              <Star className="h-3.5 w-3.5 fill-warning text-warning" />
              {r.overallRating.toFixed(1)} / 5
            </span>
          ) : (
            <span className="text-muted-foreground">—</span>
          ),
      },
    ],
    []
  );

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-3">
          <Segmented options={scopeOptions} value={effectiveScope} onChange={(v) => writeParams({ scope: v === "mine" ? undefined : v, page: undefined })} />
          <Select value={statusFilter} onValueChange={(v) => writeParams({ status: v === "ALL" ? undefined : v, page: undefined })}>
            <SelectTrigger className="h-9 w-40 bg-card" aria-label="Filter by status">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">All statuses</SelectItem>
              {REVIEW_STATUSES.map((s) => (
                <SelectItem key={s} value={s}>{statusLabel(s)}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        {canManageCycles && (
          <Button onClick={() => setCreateOpen(true)}>
            <Plus className="mr-1.5 h-4 w-4" /> New review
          </Button>
        )}
      </div>

      {reviewsQ.error ? (
        <InlineErrorMessage message={reviewsQ.error.message} error={reviewsQ.error} onRetry={() => void reviewsQ.refetch()} />
      ) : (
        <DataTable
          columns={columns}
          rows={reviewRows}
          loading={reviewsQ.isLoading}
          rowKey={reviewRowKey}
          onRowClick={setSelected}
          page={reviewsQ.data?.page}
          total={reviewsQ.data?.total}
          pageSize={15}
          onPageChange={setPage}
          emptyTitle="No reviews here yet"
          emptyDescription={
            effectiveScope === "mine"
              ? "Reviews about you will appear here once a cycle is running."
              : effectiveScope === "pending"
                ? "You have no reviews waiting to be written."
                : "No reviews have been created for this workspace yet."
          }
        />
      )}

      {selected && (
        <ReviewDialog
          key={`${selected.id}-${selected.status}-${selected.submittedAt ?? ""}`}
          review={selected}
          onClose={() => setSelected(null)}
        />
      )}

      {/* Conditional-mount (Phase 1 dialog P1 fix): unmount on close destroys
          form state, so every open starts fresh — the always-mounted version
          kept stale typed values across opens. Same pattern as ReviewDialog :222. */}
      {createOpen && <CreateReviewDialog open onOpenChange={setCreateOpen} />}
    </div>
  );
}
