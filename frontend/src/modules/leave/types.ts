// Leave module DTOs (split from `@/lib/types` per plan §6 — the `Leave`
// section moves here verbatim; `@/lib/types` is not edited in this wave and
// its copies are deleted when the types split lands in W23).

export interface LeaveTypeDTO {
  id: string;
  name: string;
  code: string | null;
  annualQuota: number;
  isPaid: boolean;
  requiresApproval: boolean;
  carryForward: boolean;
  carryForwardCap?: number | null;
  colorKey: string;
  description: string | null;
  // V16 policy layer (backend LeaveTypeDTO). `futureAccrualAdjust` is
  // deliberately NOT typed/consumed: the backend persists it as a no-op,
  // so the UI must not present it as functional.
  eligibilityJson?: string | null;
  sandwichPolicy?: string | null;
  sandwichMaxDays?: number | null;
  encashmentEligible?: boolean | null;
  encashmentMinBalanceDays?: number | string | null;
  encashmentMaxDays?: number | string | null;
  carryForwardExpiryMonths?: number | null;
  allowNegativeBalance?: boolean | null;
  // V64: requests longer than this many counted days need a supporting
  // document reference (null = no rule).
  documentRequiredAfterDays?: number | null;
}

/**
 * Parsed form of `LeaveTypeDTO.eligibilityJson` (backend
 * LeaveEligibilityPolicy — all fields optional; absent/empty = unrestricted
 * on that dimension). Unknown fields are rejected by the backend (400), so
 * this shape is exhaustive for serialization.
 */
export interface LeaveEligibilityPolicy {
  departmentIds?: string[];
  designationIds?: string[];
  locationIds?: string[];
  employmentTypes?: string[];
  minTenureMonths?: number;
  probationEligible?: boolean;
  effectiveFrom?: string;
}

export interface LeaveBalanceDTO {
  leaveTypeId: string;
  leaveTypeName: string;
  colorKey: string;
  year: number;
  entitled: number;
  used: number;
  pending: number;
  carriedForward: number;
  available: number;
  // V16 encashment preview (backend LeaveBalanceDTO): days encashable given
  // the type's retained minimum balance + cap; `encashmentEligible` is true
  // only when at least one day is encashable. Preview only — no payout here.
  encashmentEligibleDays?: number | string | null;
  encashmentEligible?: boolean | null;
}

export interface LeaveRequestDTO {
  id: string;
  employeeId: string;
  employeeName: string;
  employeeCode: string;
  leaveTypeId: string;
  leaveTypeName: string;
  colorKey: string;
  startDate: string;
  endDate: string;
  days: number;
  reason: string;
  status: string;
  reviewerEmail: string | null;
  reviewNote: string | null;
  reviewedAt: string | null;
  createdAt: string;
  // V16 half-day flag (no AM/PM on the wire): true = single-day request
  // debited 0.5 days. Null on legacy rows.
  halfDay?: boolean | null;
  // V64 AM/PM session (descriptive; null on legacy/whole-day rows).
  halfDaySession?: "AM" | "PM" | null;
  // V64 supporting-document reference (required past the type threshold).
  documentNote?: string | null;
}

/** V16 blackout row (backend LeaveBlackoutDTO); null leaveTypeId = all types. */
export interface LeaveBlackoutDTO {
  id: string;
  tenantId?: string;
  leaveTypeId: string | null;
  dateFrom: string;
  dateTo: string;
  reason: string;
  createdAt?: string | null;
  updatedAt?: string | null;
}

// Moved verbatim from src/lib/types.ts (W23, plan §6 Leave section).
export interface WhosOutEntryDTO {
  employeeId: string;
  name: string;
  employeeCode: string;
  leaveTypeName: string;
  colorKey: string;
  /** endDate (YYYY-MM-DD) of the approved leave request currently in effect. */
  returnsOn: string;
}

// ---------- List row types (endpoint supersets of the DTOs) ----------
// Moved verbatim from the old `components/tenant/timemoney/helpers.ts`
// (plan §6 split: the leave parts land with the leave module).

export type LeaveTypeRow = LeaveTypeDTO & { tenantId?: string; createdAt?: string; updatedAt?: string };

export type LeaveBalanceRow = LeaveBalanceDTO & { employeeName?: string; employeeCode?: string };
