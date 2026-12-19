// Attendance module DTOs (split from `@/lib/types` per plan §6 — the
// `Attendance` section moves here verbatim; `@/lib/types` is not edited in
// this wave and its copies are deleted when the types split lands in W23).

export interface AttendanceRecordDTO {
  id: string;
  employeeId: string;
  employeeName: string;
  employeeCode: string;
  date: string;
  checkIn: string | null;
  checkOut: string | null;
  workedMinutes: number | null;
  status: string;
  lateMinutes: number;
  overtimeMinutes: number;
  correctionStatus: string | null;
  source: string;
  /** Optional browser-reported punch location (WEB/GPS); null for kiosk/biometric punches. */
  checkInLatitude?: number | null;
  checkInLongitude?: number | null;
  checkInAccuracyMeters?: number | null;
  checkOutLatitude?: number | null;
  checkOutLongitude?: number | null;
  checkOutAccuracyMeters?: number | null;
}

export interface ShiftDTO {
  id: string;
  name: string;
  startTime: string;
  endTime: string;
  breakMinutes: number;
  graceMinutes: number;
  overtimeAfterMinutes: number;
  isDefault: boolean;
  // V13 management fields (appended server-side after assignedCount).
  // Optional on the client so pre-V13 payloads/cached rows still typecheck.
  shiftType?: string | null;
  coreStartTime?: string | null;
  coreEndTime?: string | null;
  autoCheckOutMode?: string | null;
  autoCheckOutValue?: string | null;
  expectedHoursMinutes?: number | null;
  halfDayThresholdMinutes?: number | null;
  weeklyOffDays?: number[] | null;
}

export type ShiftAssignmentSourceType =
  | "EMPLOYEE"
  | "DEPARTMENT"
  | "TEAM"
  | "LOCATION"
  | "DESIGNATION";

/** V13 effective-dated shift assignment row (employee or group source). */
export interface EffectiveShiftAssignmentDTO {
  id: string;
  tenantId?: string | null;
  employeeId: string | null;
  sourceType: ShiftAssignmentSourceType;
  sourceId: string;
  shiftId: string;
  effectiveFrom: string;
  effectiveTo: string | null;
  createdAt?: string | null;
  updatedAt?: string | null;
}

/** V13 shift swap/change request row. */
export interface ShiftSwapDTO {
  id: string;
  tenantId?: string | null;
  requesterEmployeeId: string;
  targetEmployeeId: string | null;
  requestedShiftId: string | null;
  swapDate: string;
  reason: string | null;
  status: string;
  approverEmail: string | null;
  reviewNote: string | null;
  decidedAt: string | null;
  createdAt: string;
  updatedAt?: string | null;
}

/** Resolve-preview result: the shift that applies, why, and the winning assignment (if any). */
export interface ShiftResolutionDTO {
  shift: ShiftRow;
  source: string;
  assignmentId: string | null;
}

export interface HolidayDTO {
  id: string;
  name: string;
  date: string;
  type: string;
}

export interface AttendanceCorrectionDTO {
  id: string;
  attendanceId: string;
  employeeId: string;
  employeeName: string;
  date: string;
  requestedCheckIn: string | null;
  requestedCheckOut: string | null;
  reason: string;
  status: string;
  reviewNote: string | null;
  createdAt: string;
  /** Set only on a review response that recorded an intermediate chain decision. */
  pendingApproval?: boolean | null;
  /** Level still owed a decision when the request stayed PENDING. */
  nextLevel?: number | null;
  /** Optional http(s) evidence link attached to the request. */
  evidenceUrl?: string | null;
}

// ---------- List row types (endpoint supersets of the DTOs) ----------
// Moved verbatim from the old `components/tenant/timemoney/helpers.ts`
// (plan §6 split: the attendance parts land with the attendance module).

export type ShiftRow = ShiftDTO & { tenantId?: string; createdAt?: string; updatedAt?: string };

export type HolidayRow = HolidayDTO & { tenantId?: string; createdAt?: string; updatedAt?: string };
