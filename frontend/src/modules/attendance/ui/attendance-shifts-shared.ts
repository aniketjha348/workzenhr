// Attendance shifts shared types and constants — split from
// AttendanceShifts.tsx (behaviour-preserving UI refactor).
import type { ShiftRow } from "@/modules/attendance/types";

// Endpoint supersets of the DTOs — additive fields from the shifts list.
export type ShiftRowWithCount = ShiftRow & { assignedCount?: number };

export interface RosterRow {
  employeeId: string;
  name: string;
  employeeCode: string;
  departmentName: string | null;
  shiftId: string | null;
  shiftName: string | null;
}

export interface ShiftsResponse {
  rows: ShiftRowWithCount[];
  roster?: { rows: RosterRow[]; total: number };
}

// Sentinel Select value for "no explicit shift" (clears the assignment).
export const DEFAULT_SHIFT_VALUE = "__DEFAULT__";

export const EMPTY_SHIFT_ROWS: ShiftRowWithCount[] = [];
export const EMPTY_ROSTER_ROWS: RosterRow[] = [];
export const shiftRowKey = (s: ShiftRowWithCount) => s.id;
export const rosterRowKey = (r: RosterRow) => r.employeeId;

// ---------- V13 shift-management option lists ----------

export const SHIFT_TYPE_OPTIONS = [
  { value: "FIXED", label: "Fixed" },
  { value: "FLEXIBLE", label: "Flexible" },
  { value: "ROTATING", label: "Rotating" },
  { value: "SPLIT", label: "Split" },
  { value: "OVERNIGHT", label: "Overnight" },
] as const;

export const AUTO_CHECKOUT_MODE_OPTIONS = [
  { value: "NONE", label: "None" },
  { value: "FIXED_TIME", label: "Fixed time" },
  { value: "AFTER_DURATION", label: "After duration" },
  { value: "AT_SHIFT_END", label: "At shift end" },
] as const;

// Weekday numbers match Tenant.weeklyOffDays / JS getDay(): 0=Sunday..6=Saturday
// (same numbering as the settings working-week picker).
export const WEEKDAY_OPTIONS = [
  { value: 0, label: "Sun" },
  { value: 1, label: "Mon" },
  { value: 2, label: "Tue" },
  { value: 3, label: "Wed" },
  { value: 4, label: "Thu" },
  { value: 5, label: "Fri" },
  { value: 6, label: "Sat" },
] as const;

export const ASSIGNMENT_SOURCE_TYPE_OPTIONS = [
  { value: "EMPLOYEE", label: "Employee" },
  { value: "DEPARTMENT", label: "Department" },
  { value: "TEAM", label: "Team" },
  { value: "LOCATION", label: "Location" },
  { value: "DESIGNATION", label: "Designation" },
] as const;

// Sentinel Select value for "no target employee / no requested shift" in the
// swap dialog (Radix Select cannot hold an empty-string item value).
export const NONE_VALUE = "__NONE__";
