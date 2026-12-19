"use client";

// WorkZen HR — Leave module query + mutation hooks.
//
// Thin React layer over leave-api.ts: central query keys (leave-keys.ts), one
// invalidation root (`leaveKeys.all`), and the domain toasts/pending state for
// leave mutations. Screens import these instead of calling `api` directly.

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { ApiClientError } from "@/shared/middleware/client-api.client";
import type { LeaveTypeRow } from "@/modules/leave/types";
import { leaveKeys, leaveSharedKeys } from "./leave-keys";
import * as leaveApi from "./leave-api";
import type { LeavePreviewInput, LeaveRequestInput, LeaveReviewAction, LeaveTypeWriteBody } from "./leave-api";

// ---------- queries ----------

export function useLeaveTypes<T extends LeaveTypeRow = LeaveTypeRow>({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: leaveKeys.types(),
    queryFn: () => leaveApi.fetchLeaveTypes<T>(),
    enabled,
  });
}

export function useLeaveBalances() {
  return useQuery({
    queryKey: leaveKeys.balances(),
    queryFn: leaveApi.fetchLeaveBalances,
  });
}

export function useMyLeaveRequests() {
  return useQuery({
    queryKey: leaveKeys.myRequests(),
    queryFn: leaveApi.fetchMyLeaveRequests,
  });
}

export function usePendingLeaveApprovals() {
  return useQuery({
    queryKey: leaveKeys.allRequests("PENDING"),
    queryFn: leaveApi.fetchPendingLeaveRequests,
  });
}

export function useLeaveHistory(status: string) {
  return useQuery({
    queryKey: leaveKeys.allRequests(status),
    queryFn: () => leaveApi.fetchLeaveHistory(status),
    placeholderData: keepPreviousData,
  });
}

export function useLeaveCalendar(month: string) {
  return useQuery({
    queryKey: leaveKeys.calendar(month),
    queryFn: () => leaveApi.fetchLeaveCalendar(month),
    placeholderData: keepPreviousData,
  });
}

export function useLeaveBlackouts() {
  return useQuery({
    queryKey: leaveKeys.blackouts(),
    queryFn: leaveApi.fetchLeaveBlackouts,
  });
}

/**
 * Read-only eligibility preview for the apply dialog / approval staffing:
 * every policy rejection reason is computed server-side before submit.
 * `enabled` is false until the form is complete enough to be meaningful.
 */
export function useLeavePreview(input: LeavePreviewInput | null, { enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: leaveKeys.preview(input),
    queryFn: () => leaveApi.previewLeaveRequest(input as LeavePreviewInput),
    enabled: enabled && input !== null,
    // A preview is cheap and advisory: keep the last answer while the user
    // edits dates instead of flashing an empty panel.
    placeholderData: keepPreviousData,
    staleTime: 30_000,
  });
}

export function useLeaveHolidays(year: string, enabled = true) {
  return useQuery({
    queryKey: leaveSharedKeys.holidays(year),
    queryFn: () => leaveApi.fetchLeaveHolidays(year),
    enabled: enabled && !!year,
  });
}

export function useTenantSettings({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: leaveSharedKeys.tenantSettings(),
    queryFn: leaveApi.fetchTenantSettings,
    enabled,
  });
}

export function useOrganizationOptions({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: leaveSharedKeys.organization(),
    queryFn: leaveApi.fetchOrganizationOptions,
    enabled,
  });
}

// ---------- mutations ----------

type SuccessOptions = { onSuccess?: () => void };

/** Cancel one of the caller's own pending requests. */
export function useCancelLeaveRequest({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => leaveApi.cancelLeaveRequest(id),
    onSuccess: () => {
      toast.success("Leave request cancelled — pending days released.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: leaveKeys.all });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export interface ReviewLeaveVariables {
  id: string;
  action: LeaveReviewAction;
  note?: string;
}

/** Approve/reject one request (a multi-level chain may move it to the next approver). */
export function useReviewLeaveRequest({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, action, note }: ReviewLeaveVariables) =>
      leaveApi.reviewLeaveRequest(id, action, note),
    onSuccess: (data, vars) => {
      toast.success(
        data?.pendingApproval
          ? "Approval recorded — moved to the next level."
          : vars.action === "approve"
            ? "Leave approved — balance updated."
            : "Leave rejected."
      );
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: leaveKeys.all });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export interface BulkReviewVariables {
  ids: string[];
  action: "approve" | "reject";
  note?: string;
}

export interface BulkReviewSummary {
  action: "approve" | "reject";
  total: number;
  failed: number;
  moved: number;
  done: number;
}

/**
 * Bulk decisions run per request (each has its own chain/balance), then the
 * outcomes are summarised. One failure never blocks the rest.
 */
export function useBulkReviewLeaveRequests({
  onSuccess,
}: { onSuccess?: (summary: BulkReviewSummary) => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ ids, action, note }: BulkReviewVariables): Promise<BulkReviewSummary> => {
      const results = await Promise.allSettled(
        ids.map((id) => leaveApi.reviewLeaveRequest(id, action, note))
      );
      const failed = results.filter((r) => r.status === "rejected").length;
      const moved = results.filter(
        (r): r is PromiseFulfilledResult<leaveApi.LeaveReviewResult> =>
          r.status === "fulfilled" && Boolean(r.value?.pendingApproval)
      ).length;
      return { action, total: ids.length, failed, moved, done: ids.length - failed - moved };
    },
    onSuccess: (summary) => {
      const { action, done, moved, failed } = summary;
      toast.success(
        `${done} ${action === "approve" ? "approved" : "rejected"}` +
          (moved ? `, ${moved} moved to the next approval level` : "") +
          (failed ? `, ${failed} failed` : "") +
          "."
      );
      onSuccess?.(summary);
      void qc.invalidateQueries({ queryKey: leaveKeys.all });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export interface SubmitLeaveVariables {
  body: LeaveRequestInput;
  /** Day label for the success toast, e.g. "3 days". */
  daysLabel: string;
}

/** Submit a leave request (half-day included). Errors carry domain copy. */
export function useSubmitLeaveRequest({ onSuccess }: SuccessOptions = {}) {
  return useMutation({
    mutationFn: ({ body }: SubmitLeaveVariables) => leaveApi.createLeaveRequest(body),
    onSuccess: (_data, vars) => {
      toast.success(`Leave request submitted — ${vars.daysLabel}.`);
      onSuccess?.();
    },
    onError: (err: Error) => {
      if (err instanceof ApiClientError && err.code === "INSUFFICIENT_BALANCE") {
        toast.error(`Not enough leave balance — ${err.message}`);
      } else if (err instanceof ApiClientError && err.code === "OVERLAP") {
        toast.error(`Overlapping request — ${err.message}`);
      } else {
        toast.error(err.message);
      }
    },
  });
}

/** Create or update a leave type. */
export function useSaveLeaveType({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body }: { id: string | null; body: LeaveTypeWriteBody }) =>
      leaveApi.saveLeaveType(id, body),
    onSuccess: (_data, vars) => {
      toast.success(vars.id ? "Leave type updated." : "Leave type created.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: leaveKeys.all });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useDeleteLeaveType({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => leaveApi.deleteLeaveType(id),
    onSuccess: () => {
      toast.success("Leave type deleted.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: leaveKeys.all });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

/** Add a blackout date range (blocks overlapping leave requests). */
export function useCreateLeaveBlackout({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: leaveApi.LeaveBlackoutInput) => leaveApi.createLeaveBlackout(body),
    onSuccess: () => {
      toast.success("Blackout added — overlapping leave requests will be rejected.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: leaveKeys.all });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useDeleteLeaveBlackout({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => leaveApi.deleteLeaveBlackout(id),
    onSuccess: () => {
      toast.success("Blackout deleted.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: leaveKeys.all });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}
