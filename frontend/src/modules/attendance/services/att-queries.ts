"use client";

// WorkZen HR — Attendance query + mutation hooks.
//
// Thin React layer over att-api.ts: central query keys (att-keys.ts), one
// invalidation root (`attendanceKeys.all`), and the domain toasts/pending
// state for attendance mutations.

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { fmtDate } from "@/shared/utils/format";
import { attendanceKeys, attendanceSharedKeys } from "./att-keys";
import * as attApi from "./att-api";
import type {
  AttendanceRecordsQuery,
  CorrectionReviewAction,
  HolidayWriteBody,
  ShiftAssignBody,
  ShiftAssignmentWriteBody,
  ShiftSwapWriteBody,
  ShiftWriteBody,
} from "./att-api";
import type { CorrectionBody } from "@/modules/attendance/ui/correction-payload";

// ---------- queries ----------

const LIVE_BOARD_REFETCH = () =>
  typeof document !== "undefined" && document.visibilityState === "visible" ? 60_000 : false;

export function useTodayBoard(date: string, page: number) {
  return useQuery({
    queryKey: attendanceKeys.today(date, page),
    queryFn: ({ signal }) => attApi.fetchTodayBoard(date, page, signal),
    refetchInterval: LIVE_BOARD_REFETCH,
    refetchIntervalInBackground: false,
    placeholderData: keepPreviousData,
  });
}

export function useTodaySummary(date: string) {
  return useQuery({
    queryKey: attendanceKeys.todaySummary(date),
    queryFn: ({ signal }) => attApi.fetchTodaySummary(date, signal),
    refetchInterval: LIVE_BOARD_REFETCH,
    refetchIntervalInBackground: false,
  });
}

/**
 * The signed-in employee's own shift schedule (#66). Server-resolved from
 * effective-dated assignments — the same data for every employee; only needs
 * a linked employee profile, so it is enabled by default and exposes errors
 * (e.g. NO_EMPLOYEE_PROFILE) to the caller.
 */
export function useMySchedule({
  from,
  to,
  enabled = true,
}: { from?: string; to?: string; enabled?: boolean } = {}) {
  return useQuery({
    queryKey: attendanceKeys.mySchedule(from ?? null, to ?? null),
    queryFn: ({ signal }) => attApi.fetchMySchedule({ from, to }, signal),
    enabled,
    staleTime: 60_000,
  });
}

export function useMyAttendance(month: string) {
  return useQuery({
    queryKey: attendanceKeys.me(month),
    queryFn: () => attApi.fetchMyAttendance(month),
  });
}

/** Shared cache key with the settings page — weekly-off shading only. */
export function useTenantWeeklySettings() {
  return useQuery({
    queryKey: attendanceSharedKeys.tenantSettings(),
    queryFn: attApi.fetchTenantWeeklySettings,
  });
}

export function useAttendanceRecords({ from, to, status, employeeId, readAll, page }: AttendanceRecordsQuery) {
  return useQuery({
    queryKey: attendanceKeys.records({
      from,
      to,
      status,
      scope: readAll ? employeeId : "self",
      page,
    }),
    queryFn: () => attApi.fetchAttendanceRecords({ from, to, status, employeeId, readAll, page }),
    placeholderData: keepPreviousData,
  });
}

export function useCorrections(status: string, page: number) {
  return useQuery({
    queryKey: attendanceKeys.corrections(status, page),
    queryFn: () => attApi.fetchCorrections(status, page),
    placeholderData: keepPreviousData,
  });
}

export function useHolidays(year: string) {
  return useQuery({
    queryKey: attendanceKeys.holidays(year),
    queryFn: () => attApi.fetchHolidays(year),
  });
}

export function useShifts({ staleTime }: { staleTime?: number } = {}) {
  return useQuery({
    queryKey: attendanceKeys.shifts(),
    queryFn: attApi.fetchShifts,
    ...(staleTime !== undefined ? { staleTime } : {}),
  });
}

export function useShiftAssignments(q: {
  page: number;
  sourceType?: string;
  sourceId?: string;
  shiftId?: string;
}) {
  const filterKey = [q.sourceType ?? "all", q.sourceId ?? "", q.shiftId ?? ""].join("|");
  return useQuery({
    queryKey: attendanceKeys.shiftAssignments(q.page, filterKey),
    queryFn: () => attApi.fetchShiftAssignments(q),
    placeholderData: keepPreviousData,
  });
}

/** Weekly/monthly roster board (employees × days, resolved shifts + overlays). */
export function useShiftRosterBoard(from: string, to: string) {
  return useQuery({
    queryKey: attendanceKeys.shiftRoster(from, to),
    queryFn: ({ signal }) => attApi.fetchShiftRosterBoard(from, to, signal),
    placeholderData: keepPreviousData,
  });
}

/** Finalized payroll periods overlapping a window (period-lock banner + edit block). */
export function useAttendancePeriodLocks(
  from: string,
  to: string,
  { enabled = true }: { enabled?: boolean } = {}
) {
  return useQuery({
    queryKey: attendanceKeys.periodLocks(from, to),
    queryFn: ({ signal }) => attApi.fetchAttendancePeriodLocks(from, to, signal),
    enabled,
    staleTime: 60_000,
  });
}

/**
 * Dry-run payroll impact of a correction. Runs as a keyed query (the preview
 * endpoint is a POST but read-only), enabled only once at least one corrected
 * time is set; a 4xx (invalid pair / future punch) surfaces as an error and is
 * never retried.
 */
export function useCorrectionPreview({
  attendanceId,
  checkIn,
  checkOut,
  enabled = true,
}: {
  attendanceId: string;
  checkIn?: string;
  checkOut?: string;
  enabled?: boolean;
}) {
  return useQuery({
    queryKey: attendanceKeys.correctionPreview(attendanceId, checkIn ?? "", checkOut ?? ""),
    queryFn: () =>
      attApi.previewCorrection({
        attendanceId,
        requestedCheckIn: checkIn,
        requestedCheckOut: checkOut,
      }),
    enabled: enabled && !!attendanceId && (!!checkIn || !!checkOut),
    staleTime: 30_000,
    retry: false,
  });
}

export function useShiftSwaps(status: string, page: number) {
  return useQuery({
    queryKey: attendanceKeys.shiftSwaps(status, page),
    queryFn: () => attApi.fetchShiftSwaps(status, page),
    placeholderData: keepPreviousData,
  });
}

export function useOwnRecentRecords({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: attendanceKeys.ownRecent(),
    queryFn: attApi.fetchOwnRecentRecords,
    enabled,
  });
}

export function useAssignmentOrganizationOptions({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: attendanceKeys.assignmentDialogOrganization(),
    queryFn: attApi.fetchOrganizationForAssignment,
    enabled,
    staleTime: 5 * 60_000,
  });
}

// ---------- mutations ----------

type SuccessOptions = { onSuccess?: () => void };

/** Auto check-out one open record per its shift's auto check-out mode (V13). */
export function useAutoCheckoutRecord({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (v: { id: string; date: string }) => attApi.autoCheckoutRecord(v.id),
    onSuccess: (_data, vars) => {
      toast.success(`Auto check-out applied for ${fmtDate(vars.date)}.`);
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: attendanceKeys.all });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export interface ReviewCorrectionVariables {
  id: string;
  action: CorrectionReviewAction;
  note?: string;
}

/** Approve/reject one punch-correction request (may stay PENDING on a chain). */
export function useReviewCorrection({
  onSuccess,
}: { onSuccess?: (vars: ReviewCorrectionVariables) => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, action, note }: ReviewCorrectionVariables) =>
      attApi.reviewCorrection(id, action, note),
    onSuccess: (data, vars) => {
      // An intermediate approval-chain decision leaves the request PENDING and
      // must not claim the attendance record was already corrected.
      if (data?.pendingApproval) {
        toast.success(
          data.nextLevel
            ? `Approval recorded — level ${data.nextLevel} is next.`
            : "Approval recorded — moved to the next level."
        );
      } else {
        toast.success(
          vars.action === "approve" ? "Correction approved — record updated." : "Correction rejected."
        );
      }
      onSuccess?.(vars);
      void qc.invalidateQueries({ queryKey: attendanceKeys.all });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

/** Submit a punch-correction request from the dialog. */
export function useSubmitCorrectionRequest({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: CorrectionBody) => attApi.submitCorrection(body),
    onSuccess: () => {
      toast.success("Correction request submitted for review.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: attendanceKeys.all });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useSaveHoliday({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body }: { id: string | null; body: HolidayWriteBody }) =>
      attApi.saveHoliday(id, body),
    onSuccess: (_data, vars) => {
      toast.success(vars.id ? "Holiday updated." : "Holiday added.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: attendanceKeys.holidaysRoot() });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useDeleteHoliday({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => attApi.deleteHoliday(id),
    onSuccess: () => {
      toast.success("Holiday deleted.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: attendanceKeys.holidaysRoot() });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useSaveShift({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body }: { id: string | null; body: ShiftWriteBody }) =>
      attApi.saveShift(id, body),
    onSuccess: (_data, vars) => {
      toast.success(vars.id ? "Shift updated." : "Shift created.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: attendanceKeys.shifts() });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useDeleteShift({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => attApi.deleteShift(id),
    onSuccess: () => {
      toast.success("Shift deleted.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: attendanceKeys.shifts() });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useAssignShift({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: ShiftAssignBody) => attApi.assignShift(body),
    onSuccess: (_data, vars) => {
      toast.success(
        vars.shiftId ? "Shift assigned." : "Assignment cleared — the default shift now applies."
      );
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: attendanceKeys.all });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useCreateShiftAssignment({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: ShiftAssignmentWriteBody) => attApi.createShiftAssignment(body),
    onSuccess: () => {
      toast.success("Shift assignment created.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: attendanceKeys.all });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export interface BulkAssignmentVariables {
  employeeIds: string[];
  shiftId: string;
  effectiveFrom: string;
  effectiveTo: string | null;
}

/**
 * Assign one shift to many employees at once (roster board bulk action).
 * Each employee is an independent EMPLOYEE-tier assignment row, so one
 * failure never blocks the rest; the toast reports the outcome counts.
 */
export function useBulkCreateShiftAssignments({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (vars: BulkAssignmentVariables) => {
      const results = await Promise.allSettled(
        vars.employeeIds.map((employeeId) =>
          attApi.createShiftAssignment({
            sourceType: "EMPLOYEE",
            sourceId: employeeId,
            shiftId: vars.shiftId,
            effectiveFrom: vars.effectiveFrom,
            effectiveTo: vars.effectiveTo,
          })
        )
      );
      return {
        total: results.length,
        created: results.filter((r) => r.status === "fulfilled").length,
      };
    },
    onSuccess: ({ total, created }) => {
      if (created === total) {
        toast.success(`Shift assigned to ${created} employee${created === 1 ? "" : "s"}.`);
      } else {
        toast.warning(`Shift assigned to ${created} of ${total} employees.`);
      }
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: attendanceKeys.all });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useDeleteShiftAssignment({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => attApi.deleteShiftAssignment(id),
    onSuccess: () => {
      toast.success("Assignment deleted.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: attendanceKeys.all });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

/** Resolve preview: employee + date -> effective shift and winning source. */
export function useResolveShiftAssignment() {
  return useMutation({
    mutationFn: (v: { employeeId: string; date: string }) =>
      attApi.resolveShiftAssignment(v.employeeId, v.date),
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useCreateShiftSwap({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: ShiftSwapWriteBody) => attApi.createShiftSwap(body),
    onSuccess: () => {
      toast.success("Shift swap requested.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: attendanceKeys.shiftSwapsRoot() });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useReviewShiftSwap({
  onSuccess,
}: { onSuccess?: (vars: { id: string; action: CorrectionReviewAction }) => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, action, note }: { id: string; action: CorrectionReviewAction; note?: string }) =>
      attApi.reviewShiftSwap(id, action, note),
    onSuccess: (_data, vars) => {
      toast.success(vars.action === "approve" ? "Shift swap approved." : "Shift swap rejected.");
      onSuccess?.(vars);
      void qc.invalidateQueries({ queryKey: attendanceKeys.shiftSwapsRoot() });
      void qc.invalidateQueries({ queryKey: attendanceKeys.shiftAssignmentsRoot() });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}
