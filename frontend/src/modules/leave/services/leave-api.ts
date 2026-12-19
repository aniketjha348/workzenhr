// WorkZen HR — Leave module endpoints (pure functions, no React).
//
// One place owns the URL + request body shape for every leave call. Query
// hooks (leave-queries.ts) wrap these with cache keys; tests can spy on
// `api` and assert on these contracts without rendering a component.

import { api } from "@/shared/middleware/client-api.client";
import type { ListResponse } from "@/shared/types/common.types";
import type { HolidayRow } from "@/modules/attendance/types";
import type { DepartmentDTO, DesignationDTO, LocationDTO } from "@/modules/employees/types";
import type {
  LeaveBalanceRow,
  LeaveBlackoutDTO,
  LeaveRequestDTO,
  LeaveTypeRow,
} from "@/modules/leave/types";

export interface LeaveBalancesResponse {
  rows: LeaveBalanceRow[];
  year: number;
}

export interface LeaveCalendarDay {
  date: string;
  holidays: { name: string }[];
  leaves: {
    employeeName: string;
    leaveTypeName: string;
    colorKey: string;
    halfDay?: boolean | null;
  }[];
}

export interface LeaveCalendarResponse {
  month: string;
  days: LeaveCalendarDay[];
}

export interface TenantSettingsLite {
  organization?: { weeklyOffDays?: number[] };
}

export interface OrganizationOptions {
  departments: DepartmentDTO[];
  designations: DesignationDTO[];
  locations?: LocationDTO[];
}

export interface LeaveRequestInput {
  leaveTypeId: string;
  startDate: string;
  endDate: string;
  reason: string;
  halfDay?: boolean;
  /** V64: AM/PM for a half-day request (descriptive; debit is 0.5 either way). */
  halfDaySession?: "AM" | "PM";
  /** V64: supporting-document reference when the type requires one. */
  documentNote?: string;
}

// ---------- eligibility preview (read-only mirror of the create gates) ----------

export interface LeavePreviewSegment {
  year: number;
  startDate: string;
  endDate: string;
  days: number;
  entitled: number;
  carriedForward: number;
  used: number;
  pending: number;
  available: number;
  remainingAfter: number;
}

export interface LeavePreviewBlackout {
  dateFrom: string;
  dateTo: string;
  reason: string | null;
}

export interface LeavePreviewStaffing {
  onLeaveCount: number;
  names: string[];
}

/** `exceedBalance`: WITHIN | NEGATIVE_ALLOWED | UNPAID_LOP | BLOCKED. */
export interface LeavePreviewResponse {
  leaveTypeId: string;
  employeeId: string;
  startDate: string;
  endDate: string;
  days: number;
  baseWorkingDays: number;
  halfDay: boolean;
  halfDaySession: "AM" | "PM" | null;
  segments: LeavePreviewSegment[];
  exceedBalance: "WITHIN" | "NEGATIVE_ALLOWED" | "UNPAID_LOP" | "BLOCKED";
  blockingReasons: string[];
  warnings: string[];
  blackouts: LeavePreviewBlackout[];
  overlapsExistingRequest: boolean;
  weeklyOffDaysInRange: number;
  holidayDatesInRange: string[];
  sandwichPolicy: string;
  documentRequired: boolean;
  documentRequiredAfterDays: number | null;
  documentProvided: boolean;
  eligibilityRestricted: boolean;
  eligible: boolean | null;
  staffing: LeavePreviewStaffing;
}

export interface LeavePreviewInput {
  leaveTypeId: string;
  startDate: string;
  endDate: string;
  halfDay?: boolean;
  halfDaySession?: "AM" | "PM";
  documentNote?: string;
  /** Optional target employee (approver/HR contexts); omitted = caller. */
  employeeId?: string;
}


export type LeaveReviewAction = "approve" | "reject" | "cancel";

export interface LeaveReviewResult {
  pendingApproval?: boolean;
}

export interface LeaveBlackoutInput {
  leaveTypeId: string | null;
  dateFrom: string;
  dateTo: string;
  reason: string;
}

/** Body the leave-type editor sends on create/patch. */
export interface LeaveTypeWriteBody {
  name: string;
  code: string | null;
  annualQuota: number;
  isPaid: boolean;
  requiresApproval: boolean;
  carryForward: boolean;
  accrualModel: string;
  accrualAmount: number;
  accrualCeiling: number | null;
  colorKey: string;
  eligibilityJson: string;
  sandwichPolicy: string;
  sandwichMaxDays: number | null;
  encashmentEligible: boolean;
  encashmentMinBalanceDays: number | null;
  encashmentMaxDays: number | null;
  carryForwardExpiryMonths: number | null;
  allowNegativeBalance: boolean;
  documentRequiredAfterDays: number | null;
}

// ---------- reads ----------

export function fetchLeaveTypes<T extends LeaveTypeRow = LeaveTypeRow>() {
  return api.get<ListResponse<T>>("/api/v1/tenant/leave/types");
}

export function fetchLeaveBalances() {
  return api.get<LeaveBalancesResponse>("/api/v1/tenant/leave/balances");
}

export function fetchMyLeaveRequests() {
  return api.get<ListResponse<LeaveRequestDTO>>("/api/v1/tenant/leave/requests?scope=mine&pageSize=50");
}

export function fetchPendingLeaveRequests() {
  return api.get<ListResponse<LeaveRequestDTO>>(
    "/api/v1/tenant/leave/requests?scope=all&status=PENDING&pageSize=50"
  );
}

export function fetchLeaveHistory(status: string) {
  const params = new URLSearchParams({ scope: "all", page: "1", pageSize: "50" });
  if (status !== "ALL") params.set("status", status);
  return api.get<ListResponse<LeaveRequestDTO>>(`/api/v1/tenant/leave/requests?${params.toString()}`);
}

export function fetchLeaveCalendar(month: string) {
  return api.get<LeaveCalendarResponse>(`/api/v1/tenant/leave/calendar?month=${month}`);
}

// Bare-array payload (unlike the {rows} list responses elsewhere). Normalise
// both shapes: the assumed unwrapped array, and the raw ApiResponse envelope
// ({success, data: [...]}) if it reaches the client unmodified.
export async function fetchLeaveBlackouts(): Promise<LeaveBlackoutDTO[]> {
  const res = await api.get<LeaveBlackoutDTO[] | { data: LeaveBlackoutDTO[] }>(
    "/api/v1/tenant/leave/blackouts"
  );
  return Array.isArray(res) ? res : (res?.data ?? []);
}

export function fetchLeaveHolidays(year: string) {
  return api.get<ListResponse<HolidayRow>>(`/api/v1/tenant/attendance/holidays?year=${year}`);
}

export function fetchTenantSettings() {
  return api.get<TenantSettingsLite>("/api/v1/tenant/settings");
}

export function fetchOrganizationOptions() {
  return api.get<OrganizationOptions>("/api/v1/tenant/organization");
}

// ---------- writes ----------

export function createLeaveRequest(body: LeaveRequestInput) {
  return api.post("/api/v1/tenant/leave/requests", body);
}

export function previewLeaveRequest(body: LeavePreviewInput) {
  return api.post<LeavePreviewResponse>("/api/v1/tenant/leave/requests/preview", body);
}

export function cancelLeaveRequest(id: string) {
  return api.patch(`/api/v1/tenant/leave/requests/${id}`, { action: "cancel" });
}

export function reviewLeaveRequest(id: string, action: LeaveReviewAction, note?: string) {
  return api.patch<LeaveReviewResult>(`/api/v1/tenant/leave/requests/${id}`, { action, note });
}

export function createLeaveBlackout(body: LeaveBlackoutInput) {
  return api.post("/api/v1/tenant/leave/blackouts", body);
}

export function deleteLeaveBlackout(id: string) {
  return api.del(`/api/v1/tenant/leave/blackouts/${id}`);
}

export function saveLeaveType(id: string | null, body: LeaveTypeWriteBody) {
  return id
    ? api.patch(`/api/v1/tenant/leave/types/${id}`, body)
    : api.post("/api/v1/tenant/leave/types", body);
}

export function deleteLeaveType(id: string) {
  return api.del(`/api/v1/tenant/leave/types/${id}`);
}
