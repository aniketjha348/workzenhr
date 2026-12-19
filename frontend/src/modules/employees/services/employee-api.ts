// WorkZen HR — Employees module endpoints (pure functions, no React).
//
// Directory, detail, profile sections, custom fields, organization and the
// employee-attached document/salary writes. ESS endpoints live in
// employee-ess-api.ts.

import { api } from "@/shared/middleware/client-api.client";
import type { ListResponse } from "@/shared/types/common.types";
import type {
  CustomFieldDefDTO,
  CustomFieldValueDTO,
  DepartmentTreeNodeDTO,
  EmployeeDTO,
} from "@/modules/employees/types";
import type { EmployeeDetailDTO } from "@/modules/employees/ui/employee-detail-types";
import {
  unwrapList,
  type EmployeeHistoryDTO,
  type ProfileChangeRequestDTO,
  type ProfileCompletenessDTO,
  type ProfileSectionSegment,
} from "@/modules/employees/ui/employee-profile-types";
import type {
  OrgChartDTO,
  OrgData,
  OrgKind,
} from "@/modules/employees/ui/organization/organization-types";

export type EmployeeStatusAction = "activate" | "deactivate" | "exit" | "reinstate";

export interface EmployeeListQuery {
  search: string;
  departmentId: string;
  status: string;
  employmentType: string;
  sort: string;
  direction: string;
  page: number;
}

export interface ImportEmployeesResult {
  created: number;
  failed: { row: number; error: string }[];
}

export interface SalaryRevisionWriteBody {
  employeeId: string;
  basicMonthly: number;
  hraMonthly: number;
  otherAllowancesMonthly: number;
  variablePayMonthly: number;
  effectiveFrom: string;
  note?: string;
}

export type CustomFieldValuesInput = Record<string, string | number | boolean | null>;

// ---------- reads ----------

export function fetchEmployees(q: EmployeeListQuery, signal?: AbortSignal) {
  const params = new URLSearchParams({ page: String(q.page), pageSize: "15", sort: q.sort, direction: q.direction });
  if (q.search) params.set("search", q.search);
  if (q.departmentId !== "ALL") params.set("departmentId", q.departmentId);
  if (q.status !== "ALL") params.set("status", q.status);
  if (q.employmentType !== "ALL") params.set("employmentType", q.employmentType);
  return api.get<ListResponse<EmployeeDTO>>(`/api/v1/tenant/employees?${params}`, signal);
}

export function fetchEmployee(employeeId: string) {
  return api.get<EmployeeDetailDTO>(`/api/v1/tenant/employees/${employeeId}`);
}

export async function fetchEmployeeHistory(employeeId: string): Promise<EmployeeHistoryDTO[]> {
  return unwrapList<EmployeeHistoryDTO>(
    await api.get<unknown>(`/api/v1/tenant/employees/${employeeId}/history`)
  );
}

export async function fetchProfileSection<T>(employeeId: string, segment: ProfileSectionSegment): Promise<T[]> {
  return unwrapList<T>(await api.get<unknown>(`/api/v1/tenant/employees/${employeeId}/${segment}`));
}

export function fetchProfileCompleteness(employeeId: string) {
  return api.get<ProfileCompletenessDTO>(`/api/v1/tenant/employees/${employeeId}/completeness`);
}

export async function fetchProfileChangeRequests(employeeId: string): Promise<ProfileChangeRequestDTO[]> {
  return unwrapList<ProfileChangeRequestDTO>(
    await api.get<unknown>(`/api/v1/tenant/employees/${employeeId}/profile-change-requests`)
  );
}

export function decideProfileChangeRequest(
  employeeId: string,
  requestId: string,
  action: "approve" | "reject",
  note?: string
) {
  return api.patch<ProfileChangeRequestDTO>(
    `/api/v1/tenant/employees/${employeeId}/profile-change-requests/${requestId}`,
    { action, note: note ?? null }
  );
}

export async function fetchCustomFieldValues(employeeId: string): Promise<CustomFieldValueDTO[]> {
  return unwrapList<CustomFieldValueDTO>(
    await api.get<unknown>(`/api/v1/tenant/employees/${employeeId}/custom-fields`)
  );
}

export function fetchCustomFieldDefs() {
  return api.get<CustomFieldDefDTO[]>("/api/v1/tenant/employees/custom-fields/defs");
}

export function fetchOrganization() {
  return api.get<OrgData>("/api/v1/tenant/organization");
}

export async function fetchOrganizationTree(): Promise<DepartmentTreeNodeDTO[]> {
  return unwrapList<DepartmentTreeNodeDTO>(
    await api.get<unknown>("/api/v1/tenant/organization/departments/tree")
  );
}

export function fetchOrgChart() {
  return api.get<OrgChartDTO>("/api/v1/tenant/org-chart");
}

// ---------- employee writes ----------

export function createEmployee(payload: Record<string, unknown>) {
  return api.post<{ employee: EmployeeDTO }>("/api/v1/tenant/employees", payload);
}

export function updateEmployee(employeeId: string, payload: Record<string, unknown>) {
  return api.patch<{ employee: EmployeeDTO }>(`/api/v1/tenant/employees/${employeeId}`, payload);
}

export function changeEmployeeStatus(
  employeeId: string,
  action: EmployeeStatusAction,
  exitDate?: string
) {
  return api.post<{ employee: EmployeeDTO }>(`/api/v1/tenant/employees/${employeeId}/status`, {
    action,
    ...(action === "exit" ? { exitDate } : {}),
  });
}

export function resetEmployeePassword(employeeId: string) {
  return api.post<{ tempPassword: string }>(`/api/v1/tenant/employees/${employeeId}/reset-password`);
}

export async function rehireEmployee(
  employeeId: string,
  payload: Record<string, unknown>
): Promise<EmployeeDTO | null> {
  const res = await api.post<unknown>(`/api/v1/tenant/employees/${employeeId}/rehire`, payload);
  const envelope = res as { employee?: EmployeeDTO; data?: { employee?: EmployeeDTO } };
  return envelope.employee ?? envelope.data?.employee ?? null;
}

export function importEmployees(form: FormData) {
  return api.postForm<ImportEmployeesResult>("/api/v1/tenant/employees/import", form);
}

export function exportEmployeesCsv(params: URLSearchParams) {
  return api.download(`/api/v1/tenant/employees/export?${params.toString()}`, "employees.csv");
}

export function saveSalaryRevision(body: SalaryRevisionWriteBody) {
  return api.post("/api/v1/tenant/payroll/structures", body);
}

export function uploadEmployeeDocument(form: FormData) {
  return api.postForm("/api/v1/tenant/documents", form);
}

export function downloadEmployeeDocument(documentId: string, fileName: string) {
  return api.download(`/api/v1/tenant/documents/${documentId}/download`, fileName);
}

// ---------- profile sections + custom field values ----------

export function saveProfileSectionEntry(
  employeeId: string,
  segment: ProfileSectionSegment,
  existingId: string | undefined,
  payload: Record<string, unknown>
) {
  const base = `/api/v1/tenant/employees/${employeeId}/${segment}`;
  return existingId ? api.patch(`${base}/${existingId}`, payload) : api.post(base, payload);
}

export function deleteProfileSectionEntry(
  employeeId: string,
  segment: ProfileSectionSegment,
  entryId: string
) {
  return api.del(`/api/v1/tenant/employees/${employeeId}/${segment}/${entryId}`);
}

export function saveCustomFieldValues(employeeId: string, values: CustomFieldValuesInput) {
  return api.put<CustomFieldValueDTO[]>(
    `/api/v1/tenant/employees/${employeeId}/custom-fields`,
    { values }
  );
}

// ---------- custom field definitions ----------

export function saveCustomFieldDef(id: string | null, payload: Record<string, unknown>) {
  const base = "/api/v1/tenant/employees/custom-fields/defs";
  return id
    ? api.patch<CustomFieldDefDTO>(`${base}/${id}`, payload)
    : api.post<CustomFieldDefDTO>(base, payload);
}

export function toggleCustomFieldDef(id: string, active: boolean) {
  return api.patch<CustomFieldDefDTO>(`/api/v1/tenant/employees/custom-fields/defs/${id}`, { active });
}

export function deleteCustomFieldDef(id: string) {
  return api.del<boolean>(`/api/v1/tenant/employees/custom-fields/defs/${id}`);
}

// ---------- organization writes ----------

export function saveOrgEntity(kind: OrgKind, entityId: string | null, payload: Record<string, unknown>) {
  return entityId
    ? api.patch(`/api/v1/tenant/organization/${kind}/${entityId}`, payload)
    : api.post(`/api/v1/tenant/organization/${kind}`, payload);
}

export function deleteOrgEntity(kind: OrgKind, entityId: string) {
  return api.del(`/api/v1/tenant/organization/${kind}/${entityId}`);
}
