// WorkZen HR — Attendance module endpoints (pure functions, no React).
//
// One place owns the URL + request body shape for records, corrections,
// holidays, shifts and swaps. Query hooks (att-queries.ts) wrap these with
// cache keys; biometric endpoints live in att-biometric-api.ts.

import { api } from "@/shared/middleware/client-api.client";
import type { ListResponse } from "@/shared/types/common.types";
import { addDays } from "@/shared/utils/date-utils";
import { todayStr } from "@/shared/utils/format";
import type {
  AttendanceCorrectionDTO,
  AttendanceRecordDTO,
  EffectiveShiftAssignmentDTO,
  HolidayRow,
  ShiftAssignmentSourceType,
  ShiftResolutionDTO,
  ShiftSwapDTO,
} from "@/modules/attendance/types";
import type {
  DepartmentDTO,
  DesignationDTO,
  LocationDTO,
  TeamDTO,
} from "@/modules/employees/types";
import type { ShiftsResponse } from "@/modules/attendance/ui/attendance-shifts-shared";
import type { CorrectionBody } from "@/modules/attendance/ui/correction-payload";

// ---------- response / request shapes ----------

export interface MyAttendanceResponse {
  month: string;
  records: AttendanceRecordDTO[];
  summary: {
    present: number;
    late: number;
    absent: number;
    onLeave: number;
    halfDay: number;
    holiday: number;
    totalMinutes: number;
    overtimeMinutes: number;
  };
}

export interface TodaySummaryResponse {
  totals: { present: number; late: number; absent: number; onLeave: number };
}

export interface WeeklySettingsResponse {
  organization: { weeklyOffDays?: number[] };
}

export interface OrganizationOptionsResponse {
  departments: DepartmentDTO[];
  designations: DesignationDTO[];
  teams: TeamDTO[];
  locations: LocationDTO[];
}

export interface ResolveAssignmentResponse {
  resolution: ShiftResolutionDTO;
}

export interface AttendanceRecordsQuery {
  from: string;
  to: string;
  status: string;
  employeeId: string;
  readAll: boolean;
  page: number;
}

export interface HolidayWriteBody {
  name: string;
  date: string;
  type: string;
}

export interface ShiftWriteBody {
  name: string;
  startTime: string;
  endTime: string;
  breakMinutes: number;
  graceMinutes: number;
  overtimeAfterMinutes: number;
  isDefault: boolean;
  shiftType: string;
  coreStartTime: string | null;
  coreEndTime: string | null;
  autoCheckOutMode: string;
  autoCheckOutValue: string | null;
  expectedHoursMinutes: number | null;
  halfDayThresholdMinutes: number | null;
  weeklyOffDays: number[];
}

export interface ShiftAssignBody {
  employeeId: string;
  shiftId: string | null;
}

export interface ShiftAssignmentWriteBody {
  sourceType: ShiftAssignmentSourceType;
  sourceId: string;
  shiftId: string;
  effectiveFrom: string;
  effectiveTo: string | null;
}

export interface ShiftAssignmentsQuery {
  page: number;
  sourceType?: string;
  sourceId?: string;
  shiftId?: string;
}

/** One employee × day cell of the roster board (backend ShiftRosterCellDTO). */
export interface ShiftRosterBoardCell {
  date: string;
  state: "SHIFT" | "WEEKLY_OFF" | "HOLIDAY" | "UNASSIGNED";
  shiftId: string | null;
  shiftName: string | null;
  startTime: string | null;
  endTime: string | null;
  overnight: boolean;
  holidayName: string | null;
  source: string | null;
  assignmentId: string | null;
}

export interface ShiftRosterBoardDay {
  date: string;
  dayOfWeek: string;
  holidayName: string | null;
  holidayType: string | null;
}

export interface ShiftRosterBoardEmployee {
  employeeId: string;
  name: string;
  employeeCode: string;
  departmentName: string | null;
  days: ShiftRosterBoardCell[];
}

export interface ShiftRosterBoardResponse {
  from: string;
  to: string;
  timezone: string;
  today: string;
  days: ShiftRosterBoardDay[];
  employees: ShiftRosterBoardEmployee[];
  /** Full live-employee count; employees is capped at 200. */
  total: number;
}

/** Finalized payroll period locking attendance edits (backend AttendancePeriodLockDTO). */
export interface AttendancePeriodLockDTO {
  periodMonth: number;
  periodYear: number;
  status: string;
  lockedAt: string | null;
  payGroupId: string | null;
}

export interface AttendancePeriodLockResponse {
  from: string;
  to: string;
  locks: AttendancePeriodLockDTO[];
}

export interface CorrectionPreviewBody {
  attendanceId: string;
  requestedCheckIn?: string;
  requestedCheckOut?: string;
}

/** Dry-run payroll impact of a correction (backend CorrectionPreviewResponse). */
export interface CorrectionPreviewResponse {
  attendanceId: string;
  date: string;
  currentStatus: string | null;
  currentWorkedMinutes: number | null;
  newStatus: string;
  newWorkedMinutes: number | null;
  lateMinutes: number;
  overtimeMinutes: number;
  expectedMinutes: number;
  currentLopDays: number;
  newLopDays: number;
  lopDelta: number;
  shortfallMinutes: number;
}

export interface ShiftSwapWriteBody {
  targetEmployeeId: string | null;
  requestedShiftId: string | null;
  swapDate: string;
  reason: string | null;
}

export type CorrectionReviewAction = "approve" | "reject";

// ---------- reads ----------

export function fetchAttendanceRecords(q: AttendanceRecordsQuery) {
  const params = new URLSearchParams({ from: q.from, to: q.to, page: String(q.page), pageSize: "15" });
  if (q.status !== "ALL") params.set("status", q.status);
  if (q.readAll && q.employeeId !== "ALL") params.set("employeeId", q.employeeId);
  return api.get<ListResponse<AttendanceRecordDTO>>(`/api/v1/tenant/attendance?${params.toString()}`);
}

export function fetchTodayBoard(date: string, page: number, signal?: AbortSignal) {
  return api.get<ListResponse<AttendanceRecordDTO>>(
    `/api/v1/tenant/attendance?date=${date}&page=${page}&pageSize=50`,
    signal
  );
}

export function fetchTodaySummary(date: string, signal?: AbortSignal) {
  return api.get<TodaySummaryResponse>(
    `/api/v1/tenant/attendance/summary?from=${date}&to=${date}`,
    signal
  );
}

export function fetchMyAttendance(month: string) {
  return api.get<MyAttendanceResponse>(`/api/v1/tenant/attendance/me?month=${month}`);
}

export function fetchTenantWeeklySettings() {
  return api.get<WeeklySettingsResponse>("/api/v1/tenant/settings");
}

export function fetchOwnRecentRecords() {
  return api.get<ListResponse<AttendanceRecordDTO>>(
    `/api/v1/tenant/attendance?from=${addDays(todayStr(), -30)}&to=${todayStr()}&pageSize=60`
  );
}

export function fetchCorrections(status: string, page: number) {
  const params = new URLSearchParams({ page: String(page), pageSize: "15" });
  if (status !== "ALL") params.set("status", status);
  return api.get<ListResponse<AttendanceCorrectionDTO>>(
    `/api/v1/tenant/attendance/corrections?${params.toString()}`
  );
}

export function fetchHolidays(year: string) {
  return api.get<ListResponse<HolidayRow>>(`/api/v1/tenant/attendance/holidays?year=${year}`);
}

export function fetchShifts() {
  return api.get<ShiftsResponse>("/api/v1/tenant/attendance/shifts");
}

export function fetchShiftAssignments(q: ShiftAssignmentsQuery) {
  const params = new URLSearchParams({ page: String(q.page), pageSize: "15" });
  if (q.sourceType) params.set("sourceType", q.sourceType);
  if (q.sourceId) params.set("sourceId", q.sourceId);
  if (q.shiftId) params.set("shiftId", q.shiftId);
  return api.get<ListResponse<EffectiveShiftAssignmentDTO>>(
    `/api/v1/tenant/attendance/shifts/assignments?${params.toString()}`
  );
}

/** Weekly/monthly roster board: employees × days with resolved shifts + overlays. */
export function fetchShiftRosterBoard(from: string, to: string, signal?: AbortSignal) {
  const params = new URLSearchParams({ from, to });
  return api.get<ShiftRosterBoardResponse>(
    `/api/v1/tenant/attendance/shifts/assignments/roster?${params.toString()}`,
    signal
  );
}

/** Finalized payroll periods overlapping [from, to] (period-lock indicator). */
export function fetchAttendancePeriodLocks(from: string, to: string, signal?: AbortSignal) {
  const params = new URLSearchParams({ from, to });
  return api.get<AttendancePeriodLockResponse>(
    `/api/v1/tenant/attendance/period-locks?${params.toString()}`,
    signal
  );
}

/** Dry-run a correction: same validation as submit plus the payroll-impact numbers. */
export function previewCorrection(body: CorrectionPreviewBody) {
  return api.post<CorrectionPreviewResponse>(
    "/api/v1/tenant/attendance/corrections/preview",
    body
  );
}

export function resolveShiftAssignment(employeeId: string, date: string) {
  const params = new URLSearchParams({ employeeId, date });
  return api.get<ResolveAssignmentResponse>(
    `/api/v1/tenant/attendance/shifts/assignments/resolve?${params.toString()}`
  );
}

export function fetchOrganizationForAssignment() {
  return api.get<OrganizationOptionsResponse>("/api/v1/tenant/organization");
}

export function fetchShiftSwaps(status: string, page: number) {
  const params = new URLSearchParams({ page: String(page), pageSize: "15" });
  if (status !== "ALL") params.set("status", status);
  return api.get<ListResponse<ShiftSwapDTO>>(
    `/api/v1/tenant/attendance/shift-swaps?${params.toString()}`
  );
}

// ---------- writes ----------

// corrections
export function reviewCorrection(id: string, action: CorrectionReviewAction, note?: string) {
  return api.patch<AttendanceCorrectionDTO>(`/api/v1/tenant/attendance/corrections/${id}`, {
    action,
    note,
  });
}

export function submitCorrection(body: CorrectionBody) {
  return api.post("/api/v1/tenant/attendance/corrections", body);
}

export function autoCheckoutRecord(id: string) {
  return api.post(`/api/v1/tenant/attendance/records/${id}/auto-checkout`, {});
}

// holidays
export function saveHoliday(id: string | null, body: HolidayWriteBody) {
  return id
    ? api.patch(`/api/v1/tenant/attendance/holidays/${id}`, body)
    : api.post("/api/v1/tenant/attendance/holidays", body);
}

export function deleteHoliday(id: string) {
  return api.del(`/api/v1/tenant/attendance/holidays/${id}`);
}

// shifts
export function saveShift(id: string | null, body: ShiftWriteBody) {
  return id
    ? api.patch(`/api/v1/tenant/attendance/shifts/${id}`, body)
    : api.post("/api/v1/tenant/attendance/shifts", body);
}

export function deleteShift(id: string) {
  return api.del(`/api/v1/tenant/attendance/shifts/${id}`);
}

export function assignShift(body: ShiftAssignBody) {
  return api.post("/api/v1/tenant/attendance/shifts/assign", body);
}

export function createShiftAssignment(body: ShiftAssignmentWriteBody) {
  return api.post("/api/v1/tenant/attendance/shifts/assignments", body);
}

export function deleteShiftAssignment(id: string) {
  return api.del(`/api/v1/tenant/attendance/shifts/assignments/${id}`);
}

// swaps
export function createShiftSwap(body: ShiftSwapWriteBody) {
  return api.post("/api/v1/tenant/attendance/shift-swaps", body);
}

export function reviewShiftSwap(id: string, action: CorrectionReviewAction, note?: string) {
  return api.patch(`/api/v1/tenant/attendance/shift-swaps/${id}`, { action, note });
}

// ---------- employee own shift schedule (#66) ----------

export type MyScheduleState = "SHIFT" | "WEEKLY_OFF" | "HOLIDAY" | "UNASSIGNED";

export interface MyScheduleShiftDTO {
  id: string;
  name: string;
  startTime: string;
  endTime: string;
  breakMinutes: number;
  expectedMinutes: number;
  shiftType: string | null;
  overnight: boolean;
  defaultShift: boolean;
}

export interface MyScheduleDayDTO {
  date: string;
  dayOfWeek: string;
  state: MyScheduleState;
  shift: MyScheduleShiftDTO | null;
  holidayName: string | null;
  source: string | null;
  shiftChanged: boolean;
}

export interface MyScheduleResponse {
  timezone: string;
  today: string;
  days: MyScheduleDayDTO[];
}

/** GET /attendance/my-schedule — the signed-in employee's resolved shift schedule. */
export function fetchMySchedule(
  params: { from?: string; to?: string } = {},
  signal?: AbortSignal
) {
  const qs = new URLSearchParams();
  if (params.from) qs.set("from", params.from);
  if (params.to) qs.set("to", params.to);
  const query = qs.toString();
  return api.get<MyScheduleResponse>(
    `/api/v1/tenant/attendance/my-schedule${query ? `?${query}` : ""}`,
    signal
  );
}
