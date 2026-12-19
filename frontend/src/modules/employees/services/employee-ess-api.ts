// WorkZen HR — ESS ("My Workspace") endpoints (pure functions, no React).
//
// The personal landing page: summary, punch in/out, quick leave request,
// flexible benefit plan (FBP) choices + proofs, tax declarations + proofs and
// tax certificates. Payroll owns the FBP/tax backends; this module keeps the
// ESS-facing URL + payload shapes in one place and reuses payroll's list
// normalizers so the wire tolerance stays identical.

import { api } from "@/shared/middleware/client-api.client";
import {
  unwrapList,
  type ProfileChangeRequestDTO,
} from "@/modules/employees/ui/employee-profile-types";
import type { AnnouncementDTO } from "@/modules/communications/types";
import type { AttendanceRecordDTO, HolidayDTO } from "@/modules/attendance/types";
import type { LeaveBalanceDTO, LeaveRequestDTO } from "@/modules/leave/types";
import type {
  EmployeeFbpAllocationDTO,
  FbpProofDTO,
  PayslipDTO,
  TaxCertificateDTO,
} from "@/modules/payroll/types";
import { normalizeFbpList } from "@/modules/payroll/ui/fbp-helpers";
import {
  FBP_PROOF_ME_LIST_PATH,
  FBP_PROOF_SUBMIT_PATH,
  normalizeFbpProofList,
} from "@/modules/payroll/ui/fbp-proofs-shared";

export interface EssSummaryDTO {
  todayAttendance: AttendanceRecordDTO | null;
  balances: LeaveBalanceDTO[];
  myRequests: LeaveRequestDTO[];
  payslips: PayslipDTO[];
  announcements: AnnouncementDTO[];
  holidays: HolidayDTO[];
  profile: {
    employeeId: string;
    name: string;
    employeeCode: string;
    designation: string | null;
    department: string | null;
    joiningDate: string;
    phone: string | null;
    dateOfBirth: string | null;
    gender: string | null;
    address: string | null;
    city: string | null;
    state: string | null;
    pincode: string | null;
    emergencyContactName: string | null;
    emergencyContactPhone: string | null;
  } | null;
}

export interface EssProfileChangeInput {
  changes: Record<string, string | null>;
  note?: string;
}

export interface EssLeaveRequestInput {
  leaveTypeId: string;
  startDate: string;
  endDate: string;
  reason: string;
}

/** One direct report in the MSS team pulse (`GET /ess/team`). */
export interface EssTeamMemberDTO {
  employeeId: string;
  name: string;
  employeeCode: string | null;
  designation: string | null;
  department: string | null;
  employmentStatus: string | null;
  attendanceStatus: string | null;
  onLeaveTypeName: string | null;
  pendingLeaveCount: number;
}

export interface EssTeamDTO {
  members: EssTeamMemberDTO[];
  attendanceVisible: boolean;
  present: number;
  absent: number;
  onLeave: number;
  pendingRequests: number;
}

export interface EssFbpAllocationInput {
  planId: string;
  componentId: string;
  monthlyAmount: number;
  financialYear: string;
}

export interface EssFbpProofInput {
  planId: string;
  componentId: string;
  financialYear: string;
  claimedAmount: number;
}

export interface EssTaxProfileRow {
  hasProfile: boolean;
  declarationStatus?: string;
  reviewedByEmail?: string | null;
  reviewNote?: string | null;
  declarations: Record<string, number>;
}

export interface EssProofRow {
  id: string;
  section: string;
  label: string;
  amount: number;
  status: string;
}

export interface EssTaxSubmitInput {
  employeeId: string | null;
  financialYear: string;
}

export interface EssTaxProofInput {
  employeeId: string | null;
  financialYear: string;
  section: string;
  label: string;
  amount: number;
}

// ---------- reads ----------

export function fetchEssSummary() {
  return api.get<EssSummaryDTO>("/api/v1/tenant/ess");
}

export function fetchEssTeam(signal?: AbortSignal) {
  return api.get<EssTeamDTO>("/api/v1/tenant/ess/team", signal);
}

export async function fetchEssProfileChangeRequests(): Promise<ProfileChangeRequestDTO[]> {
  return unwrapList<ProfileChangeRequestDTO>(
    await api.get<unknown>("/api/v1/tenant/ess/profile-change-requests")
  );
}

export async function fetchEssFbpAllocations(financialYear: string): Promise<EmployeeFbpAllocationDTO[]> {
  return normalizeFbpList<EmployeeFbpAllocationDTO>(
    await api.get<unknown>(
      `/api/v1/tenant/payroll/fbp-allocations/me?financialYear=${encodeURIComponent(financialYear)}`
    )
  );
}

export async function fetchEssFbpProofs(financialYear: string): Promise<FbpProofDTO[]> {
  return normalizeFbpProofList(
    await api.get<unknown>(`${FBP_PROOF_ME_LIST_PATH}?financialYear=${encodeURIComponent(financialYear)}`)
  );
}

export function fetchEssFbpCatalog() {
  return api.get<unknown>("/api/v1/tenant/payroll/fbp-allocations/me/catalog");
}

export async function fetchEssTaxCertificates(): Promise<TaxCertificateDTO[]> {
  return normalizeFbpList<TaxCertificateDTO>(
    await api.get<unknown>("/api/v1/tenant/payroll/tax-certificates/mine")
  );
}

export function downloadEssTaxCertificate(certificateId: string, fileName: string) {
  return api.download(`/api/v1/tenant/payroll/tax-certificates/${certificateId}/download`, fileName);
}

export function fetchEssTaxDeclarations(financialYear: string, signal?: AbortSignal) {
  return api.get<{ rows: EssTaxProfileRow[] }>(
    `/api/v1/tenant/payroll/tax-profiles?financialYear=${encodeURIComponent(financialYear)}&scope=mine`,
    signal
  );
}

export function fetchEssTaxProofs(financialYear: string, signal?: AbortSignal) {
  return api.get<{ rows: EssProofRow[] }>(
    `/api/v1/tenant/payroll/tax-profiles/proofs?financialYear=${encodeURIComponent(financialYear)}`,
    signal
  );
}

// ---------- writes ----------

export function essPunch(
  action: "check-in" | "check-out",
  location?: { latitude: number; longitude: number; accuracyMeters: number | null } | null,
) {
  return api.post(
    `/api/v1/tenant/attendance/${action}`,
    location
      ? {
          latitude: location.latitude,
          longitude: location.longitude,
          accuracyMeters: location.accuracyMeters,
        }
      : {},
  );
}

export function submitEssLeaveRequest(body: EssLeaveRequestInput) {
  return api.post("/api/v1/tenant/leave/requests", body);
}

export function createEssProfileChangeRequest(body: EssProfileChangeInput) {
  return api.post<ProfileChangeRequestDTO>("/api/v1/tenant/ess/profile-change-requests", body);
}

export function cancelEssProfileChangeRequest(id: string) {
  return api.post<ProfileChangeRequestDTO>(
    `/api/v1/tenant/ess/profile-change-requests/${id}/cancel`
  );
}

export function saveEssFbpAllocation(body: EssFbpAllocationInput) {
  return api.post("/api/v1/tenant/payroll/fbp-allocations/me", body);
}

export function submitEssFbpProof(body: EssFbpProofInput) {
  return api.post(FBP_PROOF_SUBMIT_PATH, body);
}

export function submitEssTaxDeclarations(body: EssTaxSubmitInput) {
  return api.post("/api/v1/tenant/payroll/tax-profiles/submit", body);
}

export function addEssTaxProof(body: EssTaxProofInput) {
  return api.post("/api/v1/tenant/payroll/tax-profiles/proofs", body);
}
