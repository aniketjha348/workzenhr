// Attendance insight helpers (pure, client-safe) for the issue #109 depth work:
// evidence-link sanitising, correction payroll-impact copy, payroll period
// locks and the daily missed-punch exception list. Unit-tested in
// tests/modules/attendance/attendance-insights.test.ts.

import type {
  AttendancePeriodLockDTO,
  CorrectionPreviewResponse,
} from "@/modules/attendance/services/att-api";
import type { AttendanceCorrectionDTO, AttendanceRecordDTO } from "@/modules/attendance/types";
import { fmtMinutes } from "@/shared/utils/format";
import { MONTH_NAMES } from "@/shared/utils/date-utils";

/**
 * Evidence links are rendered as anchors, so only http(s) survives: a
 * `javascript:` or `data:` URL from a pasted note must never become a link.
 */
export function safeEvidenceUrl(value: string | null | undefined): string | null {
  if (!value) return null;
  try {
    const url = new URL(value.trim());
    return url.protocol === "http:" || url.protocol === "https:" ? url.toString() : null;
  } catch {
    return null;
  }
}

function signedLop(value: number): string {
  const fixed = Math.abs(value).toFixed(1).replace(/\.0$/, "");
  if (value === 0) return "0";
  return `${value > 0 ? "+" : "−"}${fixed}`;
}

/**
 * One-line payroll impact for the correction dialog: LOP before → after with
 * the signed delta, worked minutes vs the shift, and any shortfall. LOP comes
 * from the backend's dry run (ABSENT 1.0 / HALF_DAY 0.5 mapping).
 */
export function correctionImpactLine(preview: CorrectionPreviewResponse): string {
  const lop =
    preview.lopDelta === 0
      ? `LOP unchanged (${preview.newLopDays} day${preview.newLopDays === 1 ? "" : "s"})`
      : `this change ${preview.lopDelta > 0 ? "adds" : "removes"} ${Math.abs(preview.lopDelta)} LOP day${
          Math.abs(preview.lopDelta) === 1 ? "" : "s"
        } (${preview.currentLopDays} → ${preview.newLopDays}, ${signedLop(preview.lopDelta)})`;
  const worked =
    preview.newWorkedMinutes === null
      ? "no check-out yet"
      : `${fmtMinutes(preview.newWorkedMinutes)} worked vs ${fmtMinutes(preview.expectedMinutes)} expected`;
  const shortfall =
    preview.shortfallMinutes > 0 ? ` · ${fmtMinutes(preview.shortfallMinutes)} short` : "";
  return `${lop} · ${worked}${shortfall}`;
}

/** Locking payroll run covering the date's month, if any. */
export function lockForDate(
  locks: AttendancePeriodLockDTO[] | undefined,
  date: string | null | undefined
): AttendancePeriodLockDTO | null {
  if (!locks || !date) return null;
  const [year, month] = date.slice(0, 7).split("-").map(Number);
  return (
    locks.find((lock) => lock.periodYear === year && lock.periodMonth === month) ?? null
  );
}

export function periodLockLabel(lock: AttendancePeriodLockDTO): string {
  return `${MONTH_NAMES[lock.periodMonth - 1]} ${lock.periodYear}`;
}

export function periodLockMessage(lock: AttendancePeriodLockDTO): string {
  return `Payroll for ${periodLockLabel(lock)} is locked (${lock.status}) — attendance edits are blocked.`;
}

export type AttendanceExceptionKind = "MISSING_CHECK_OUT" | "MISSING_CHECK_IN";

export interface AttendanceException {
  record: AttendanceRecordDTO;
  kind: AttendanceExceptionKind;
  label: string;
}

/**
 * Missed punches on the board: a check-in with no check-out (still open) and a
 * check-out with no check-in. Rows without any punch are not exceptions (the
 * nightly sync marks absentees); only half-finished punches are.
 */
export function attendanceExceptions(rows: AttendanceRecordDTO[]): AttendanceException[] {
  const exceptions: AttendanceException[] = [];
  for (const record of rows) {
    if (record.checkIn && !record.checkOut) {
      exceptions.push({ record, kind: "MISSING_CHECK_OUT", label: "Missing check-out" });
    } else if (!record.checkIn && record.checkOut) {
      exceptions.push({ record, kind: "MISSING_CHECK_IN", label: "Missing check-in" });
    }
  }
  return exceptions.sort((a, b) =>
    (a.record.employeeName ?? "").localeCompare(b.record.employeeName ?? "")
  );
}

/** Rejected correction that the employee may resubmit with the same target. */
export function isResubmittable(correction: AttendanceCorrectionDTO): boolean {
  return correction.status === "REJECTED";
}
