"use client";

// Leave — "My leave" tab (default for everyone). Balance cards, the apply
// dialog with a live working-day count (weekly-off days + holidays excluded) and the
// caller's own requests with cancel-while-pending.

import { useCallback, useMemo, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { CalendarCheck, CalendarDays, CalendarPlus, ClipboardList, Clock, X } from "lucide-react";
import { navigate, useRoute } from "@/components/layout/router.client";
import { buildQueryString } from "@/shared/utils/use-url-state.client";
import type { LeaveRequestDTO } from "@/modules/leave/types";
import { fmtDate } from "@/shared/utils/format";
import { leaveKeys } from "@/modules/leave/services/leave-keys";
import {
  useCancelLeaveRequest,
  useLeaveBalances,
  useMyLeaveRequests,
} from "@/modules/leave/services/leave-queries";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MetricCard } from "@/components/shared/MetricCard";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Progress } from "@/components/ui/progress";
import {
  Tooltip, TooltipContent, TooltipProvider, TooltipTrigger,
} from "@/components/ui/tooltip";
import { ColorDot } from "@/components/shared/ColorDot";
import { LeaveTypeChip } from "./LeaveTypeChip";
import { leaveColor } from "./leave-colors";
import { formatLeaveDays, leaveDaysLabel } from "./leave-format";
import { ApplyLeaveDialog } from "./ApplyLeaveDialog";

const EMPTY_LEAVE_ROWS: LeaveRequestDTO[] = [];
const leaveRowKey = (r: LeaveRequestDTO) => r.id;

// `canRequest` (leave:request) is computed by LeavePage — the page owns
// all permission gating in this module (Task F / M2); server remains the
// authority, this only avoids rendering a button whose submit would 403.
// Default is FALSE (fail-closed, I-1): the sole production caller
// (LeavePage) always passes it explicitly, so a future/direct caller
// omitting the prop must not resurrect the dead-end Apply button.
export function MyLeaveTab({ canRequest = false }: { canRequest?: boolean }) {
  const qc = useQueryClient();
  const route = useRoute();
  const [applyOpen, setApplyOpen] = useState(false);
  const [cancelling, setCancelling] = useState<LeaveRequestDTO | null>(null);
  const actionParam = route.query.action;
  const effectiveApplyOpen = applyOpen || (canRequest && actionParam === "new");
  const handleApplyOpenChange = useCallback(
    (next: boolean) => {
      setApplyOpen(next);
      if (!next && actionParam === "new") {
        navigate(`${route.path}${buildQueryString(route.query, { action: undefined })}`, { replace: true });
      }
    },
    [actionParam, route.path, route.query],
  );

  const { data: balances, isLoading: balancesLoading, isError: balancesIsError, error: balancesError, refetch: refetchBalances } = useLeaveBalances();
  const { data: requests, isLoading: requestsLoading, isError: requestsError, refetch: refetchRequests } = useMyLeaveRequests();

  const cancel = useCancelLeaveRequest({ onSuccess: () => setCancelling(null) });

  const balanceRows = (balances?.rows ?? []).filter((b, i, arr) => arr.findIndex((x) => x.leaveTypeId === b.leaveTypeId) === i);

  // Tier B: the actions column captures only the stable `setCancelling`
  // setter; every other render references only module imports.
  const columns = useMemo<Column<LeaveRequestDTO>[]>(
    () => [
      {
        key: "type",
        header: "Type",
        render: (r) => <LeaveTypeChip name={r.leaveTypeName} colorKey={r.colorKey} />,
      },
      {
        key: "dates",
        header: "Dates",
        render: (r) => (
          <span className="whitespace-nowrap">
            {fmtDate(r.startDate)}
            {r.startDate !== r.endDate && <> – {fmtDate(r.endDate)}</>}
          </span>
        ),
      },
      { key: "days", header: "Days", render: (r) => <span className="tabular-nums">{formatLeaveDays(r.days)}</span> },
      {
        key: "reason",
        header: "Reason",
        render: (r) => <span className="line-clamp-1 max-w-56 text-muted-foreground">{r.reason}</span>,
      },
      {
        key: "status",
        header: "Status",
        render: (r) => (
          <div className="flex items-center gap-1.5">
            <StatusBadge value={r.status} />
            {r.reviewNote && (
              <TooltipProvider delayDuration={100}>
                <Tooltip>
                  <TooltipTrigger asChild>
                    <Button variant="ghost" size="icon" className="h-8 w-8" aria-label="Review note">
                      <span className="text-xs font-semibold text-muted-foreground">i</span>
                    </Button>
                  </TooltipTrigger>
                  <TooltipContent className="max-w-64">{r.reviewNote}</TooltipContent>
                </Tooltip>
              </TooltipProvider>
            )}
          </div>
        ),
      },
      {
        key: "actions",
        header: "",
        className: "w-24 text-right",
        render: (r) =>
          r.status === "PENDING" ? (
            <Button variant="outline" size="sm" className="h-7 text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle" onClick={() => setCancelling(r)}>
              <X className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Cancel
            </Button>
          ) : (
            <span />
          ),
      },
    ],
    [setCancelling],
  );
  const handleRetry = useCallback(() => {
    void refetchRequests();
  }, [refetchRequests]);
  const handleRetryBalances = useCallback(() => {
    void refetchBalances();
  }, [refetchBalances]);

  const balanceTotals = balanceRows.reduce(
    (acc, b) => ({
      available: acc.available + Number(b.available || 0),
      used: acc.used + Number(b.used || 0),
      pending: acc.pending + Number(b.pending || 0),
    }),
    { available: 0, used: 0, pending: 0 }
  );
  const openRequests = (requests?.rows ?? []).filter((r) => r.status === "PENDING").length;

  return (
    <div className="space-y-4">
      {!balancesLoading && !balancesIsError && balanceRows.length > 0 && (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
          <MetricCard
            label="Available balance"
            value={`${formatLeaveDays(balanceTotals.available)} days`}
            icon={CalendarDays}
            iconColor="text-primary-strong"
            iconBgColor="bg-primary/10"
            description="Across leave types"
          />
          <MetricCard
            label="Used days"
            value={formatLeaveDays(balanceTotals.used)}
            icon={CalendarCheck}
            iconColor="text-success"
            iconBgColor="bg-success-subtle"
            description={`In ${balances?.year ?? new Date().getFullYear()}`}
          />
          <MetricCard
            label="Awaiting approval"
            value={`${formatLeaveDays(balanceTotals.pending)} days`}
            icon={Clock}
            iconColor="text-warning-foreground dark:text-warning"
            iconBgColor="bg-warning-subtle"
            description="Pending requests"
          />
          <MetricCard
            label="Open requests"
            value={openRequests}
            icon={ClipboardList}
            iconColor="text-info"
            iconBgColor="bg-info-subtle"
            description="Filed by you"
          />
        </div>
      )}

      <div className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-sm font-semibold">Balances — {balances?.year ?? new Date().getFullYear()}</h2>
          {canRequest && (
            <Button onClick={() => setApplyOpen(true)}>
              <CalendarPlus className="mr-1.5 h-4 w-4" aria-hidden="true" /> Apply for leave
            </Button>
          )}
        </div>
        {balancesLoading ? (
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            {Array.from({ length: 4 }).map((_, i) => (
              <div key={i} className="h-28 animate-pulse rounded-lg border bg-muted/30" />
            ))}
          </div>
        ) : balancesIsError ? (
          <InlineErrorMessage message={balancesError?.message ?? "Couldn't load leave balances."} error={balancesError} onRetry={handleRetryBalances} />
        ) : balanceRows.length === 0 ? (
          <EmptyState title="No leave balances yet" description="Balances appear once your workspace configures leave types." />
        ) : (
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            {balanceRows.map((b) => {
              const usedPct = b.entitled > 0 ? Math.min(100, Math.round((b.used / b.entitled) * 100)) : 0;
              return (
                <div key={b.leaveTypeId} className="rounded-lg border bg-card p-4 shadow-xs">
                  <div className="flex items-center gap-2">
                    <ColorDot color={leaveColor(b.colorKey)} />
                    <p className="truncate text-sm font-medium">{b.leaveTypeName}</p>
                  </div>
                  <p className="mt-2 text-2xl font-semibold tabular-nums">
                    {formatLeaveDays(b.available)}
                    <span className="ml-1 text-sm font-normal text-muted-foreground">days available</span>
                  </p>
                  <Progress value={usedPct} aria-label={`${b.leaveTypeName} leave used: ${usedPct}%`} className="mt-2.5 h-1.5" />
                  <p className="mt-1.5 text-xs text-muted-foreground">
                    {formatLeaveDays(b.used)} of {formatLeaveDays(b.entitled)} used
                    {b.carriedForward > 0 && <span> · +{formatLeaveDays(b.carriedForward)} carried forward</span>}
                    {b.pending > 0 && <span className="text-warning-foreground dark:text-warning"> · {formatLeaveDays(b.pending)} pending approval</span>}
                  </p>
                  {b.encashmentEligible && Number(b.encashmentEligibleDays ?? 0) > 0 && (
                    <p className="mt-1 text-xs">
                      <span className="font-medium text-success dark:text-success">
                        Encashable: up to {leaveDaysLabel(b.encashmentEligibleDays)}
                      </span>{" "}
                      <span className="text-muted-foreground">(the type&apos;s minimum balance must remain)</span>
                    </p>
                  )}
                </div>
              );
            })}
          </div>
        )}
      </div>

      <div className="space-y-3">
        <h2 className="text-sm font-semibold">My requests</h2>
        <DataTable
          columns={columns}
          rows={requests?.rows ?? EMPTY_LEAVE_ROWS}
          loading={requestsLoading}
          error={requestsError}
          onRetry={handleRetry}
          rowKey={leaveRowKey}
          compact
          emptyTitle="No leave requests yet"
          emptyDescription="Apply for leave and track approvals here."
        />
      </div>

      <ApplyLeaveDialog
        open={effectiveApplyOpen}
        onOpenChange={handleApplyOpenChange}
        initialTypeId={route.query.type}
        onApplied={() => {
          handleApplyOpenChange(false);
          qc.invalidateQueries({ queryKey: leaveKeys.all });
        }}
      />

      <ConfirmDialog
        open={!!cancelling}
        onOpenChange={(open) => !open && setCancelling(null)}
        title="Cancel this leave request?"
        description={
          cancelling
            ? `${cancelling.leaveTypeName}, ${fmtDate(cancelling.startDate)} – ${fmtDate(cancelling.endDate)} (${leaveDaysLabel(cancelling.days)}). Pending days are returned to your balance.`
            : ""
        }
        confirmLabel="Cancel request"
        destructive
        onConfirm={async () => {
          if (cancelling) await cancel.mutateAsync(cancelling.id);
        }}
      />
    </div>
  );
}
