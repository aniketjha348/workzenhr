"use client";

// Attendance — "Work from home" tab (issue #64). Employees submit and track
// WFH requests; approvers with attendance:approve_wfh (or chain approvers via
// the Inbox) review all requests; settings:manage holders edit the tenant
// policy. Server-side validation owns date conflicts and policy limits — the
// screen only surfaces the result and the error copy.

import { useCallback, useState } from "react";
import { CalendarCheck, Check, Plus, Settings2, X } from "lucide-react";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { buildQueryString, useUrlString } from "@/shared/utils/use-url-state.client";
import { navigate, useRoute } from "@/components/layout/router.client";
import { fmtDate } from "@/shared/utils/format";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState } from "@/components/shared/EmptyState";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatusBadge } from "@/components/shared/StatusBadge";
import {
  useDecideWfhRequest,
  useWfhPolicy,
  useWfhRequests,
} from "@/modules/attendance/services/att-wfh-queries";
import type { WfhRequestDTO } from "@/modules/attendance/services/att-wfh-api";
import { WfhRequestDialog } from "./WfhRequestDialog";
import { WfhPolicyDialog } from "./WfhPolicyDialog";

const STATUS_OPTIONS = [
  { value: "ALL", label: "All statuses" },
  { value: "PENDING", label: "Pending" },
  { value: "APPROVED", label: "Approved" },
  { value: "REJECTED", label: "Rejected" },
  { value: "CANCELLED", label: "Cancelled" },
];

const PAGE_SIZE = 15;

function formatDays(value: number | string): string {
  const num = Number(value);
  if (!Number.isFinite(num)) return String(value);
  return `${Number.isInteger(num) ? num : num.toFixed(1)} day${num === 1 ? "" : "s"}`;
}

function rangeLabel(row: WfhRequestDTO): string {
  const start = fmtDate(row.startDate);
  if (row.startDate === row.endDate) return start;
  return `${start} – ${fmtDate(row.endDate)}`;
}

export function WfhTab() {
  const permissions = usePermissions();
  const session = useTenantSession();
  const route = useRoute();
  const canRequest = hasPerm(permissions, "attendance:request_wfh");
  const canApprove = hasPerm(permissions, "attendance:approve_wfh");
  const canManagePolicy = hasPerm(permissions, "settings:manage");
  const myEmployeeId = session?.user.employeeId ?? null;

  const [status, setStatus] = useUrlString("status", "ALL");
  const [scopeParam, setScopeParam] = useUrlString("scope", "mine");
  const scope: "mine" | "all" = canApprove && scopeParam === "all" ? "all" : "mine";
  const [page, setPage] = useState(1);
  const [requestOpen, setRequestOpen] = useState(false);
  const [policyOpen, setPolicyOpen] = useState(false);

  // Deep link from the ESS quick action: ?action=new opens the request dialog.
  const actionParam = route.query.action;
  const effectiveRequestOpen = requestOpen || (canRequest && actionParam === "new");
  const handleRequestOpenChange = useCallback(
    (next: boolean) => {
      setRequestOpen(next);
      if (!next && actionParam === "new") {
        navigate(`${route.path}${buildQueryString(route.query, { action: undefined })}`, { replace: true });
      }
    },
    [actionParam, route.path, route.query]
  );

  const list = useWfhRequests({ scope, status, page, pageSize: PAGE_SIZE });
  const policy = useWfhPolicy({ enabled: canRequest || canManagePolicy });
  const decide = useDecideWfhRequest();

  const rows = list.data?.rows ?? [];
  const total = list.data?.total ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  const onRetry = useCallback(() => void list.refetch(), [list]);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <p className="text-sm text-muted-foreground">
          {canRequest
            ? "Request remote work for a date range. Your approver or HR reviews it, and conflicts with leave are checked automatically."
            : "Work from home requests routed to you for review."}
        </p>
        <div className="flex flex-wrap gap-2">
          {canManagePolicy && policy.data && (
            <Button variant="outline" size="sm" onClick={() => setPolicyOpen(true)}>
              <Settings2 className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Policy
            </Button>
          )}
          {canRequest && (
            <Button size="sm" onClick={() => handleRequestOpenChange(true)}>
              <Plus className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Request WFH
            </Button>
          )}
        </div>
      </div>

      <div className="flex flex-wrap items-end gap-3">
        <FilterSelect label="Status" value={status} onChange={(v) => { setStatus(v); setPage(1); }} options={STATUS_OPTIONS} className="w-44" />
        {canApprove && (
          <FilterSelect
            label="Scope"
            value={scope}
            onChange={(v) => { setScopeParam(v); setPage(1); }}
            options={[
              { value: "mine", label: "My requests" },
              { value: "all", label: "All requests" },
            ]}
            className="w-44"
          />
        )}
      </div>

      {list.isLoading ? (
        <div className="space-y-2" role="status" aria-label="Loading work from home requests">
          <Skeleton className="h-20 rounded-lg" />
          <Skeleton className="h-20 rounded-lg" />
        </div>
      ) : list.isError ? (
        <InlineErrorMessage
          message={list.error instanceof Error ? list.error.message : "Could not load work from home requests."}
          error={list.error}
          onRetry={onRetry}
        />
      ) : rows.length === 0 ? (
        <EmptyState
          icon={CalendarCheck}
          title="No work from home requests"
          description={
            canRequest
              ? "Requests you submit appear here with their approval status."
              : "Nothing has been routed for review yet."
          }
        />
      ) : (
        <ul className="space-y-2">
          {rows.map((row) => {
            const own = myEmployeeId !== null && row.employeeId === myEmployeeId;
            const pending = row.status === "PENDING";
            const rowBusy = decide.isPending && decide.variables?.id === row.id;
            return (
              <li key={row.id} className="rounded-lg border bg-card p-3">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="min-w-0">
                    <p className="flex flex-wrap items-center gap-2 text-sm font-medium">
                      {!own && row.employeeName ? `${row.employeeName} · ` : ""}
                      {rangeLabel(row)}
                      <StatusBadge value={row.status} />
                      {row.halfDay && <Badge variant="outline">Half day</Badge>}
                    </p>
                    <p className="mt-0.5 text-xs text-muted-foreground">
                      {formatDays(row.days)}
                      {row.reason ? ` · ${row.reason}` : ""}
                    </p>
                    {row.reviewNote && (
                      <p className="mt-1 text-xs text-muted-foreground">
                        Review note: {row.reviewNote}
                        {row.approverEmail ? ` — ${row.approverEmail}` : ""}
                      </p>
                    )}
                  </div>
                  <div className="flex flex-wrap gap-2">
                    {own && pending && (
                      <Button
                        size="sm"
                        variant="outline"
                        disabled={rowBusy}
                        onClick={() => decide.mutate({ id: row.id, action: "cancel" })}
                      >
                        {rowBusy ? "Cancelling…" : "Cancel"}
                      </Button>
                    )}
                    {canApprove && !own && pending && scope === "all" && (
                      <>
                        <Button
                          size="sm"
                          disabled={rowBusy}
                          onClick={() => decide.mutate({ id: row.id, action: "approve" })}
                        >
                          <Check className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Approve
                        </Button>
                        <Button
                          size="sm"
                          variant="outline"
                          disabled={rowBusy}
                          onClick={() => decide.mutate({ id: row.id, action: "reject" })}
                        >
                          <X className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Reject
                        </Button>
                      </>
                    )}
                  </div>
                </div>
              </li>
            );
          })}
        </ul>
      )}

      {total > PAGE_SIZE && (
        <div className="flex items-center justify-between gap-2">
          <Button variant="outline" size="sm" disabled={page <= 1} onClick={() => setPage((p) => p - 1)}>
            Previous
          </Button>
          <span className="text-xs text-muted-foreground">
            Page {page} of {totalPages}
          </span>
          <Button variant="outline" size="sm" disabled={page >= totalPages} onClick={() => setPage((p) => p + 1)}>
            Next
          </Button>
        </div>
      )}

      <WfhRequestDialog
        open={effectiveRequestOpen}
        onOpenChange={handleRequestOpenChange}
        policy={policy.data?.policy}
      />
      {canManagePolicy && policy.data && (
        <WfhPolicyDialog open={policyOpen} onOpenChange={setPolicyOpen} policy={policy.data.policy} />
      )}
    </div>
  );
}
