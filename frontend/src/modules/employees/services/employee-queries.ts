"use client";

// WorkZen HR — Employees module query + mutation hooks.
//
// Thin React layer over employee-api.ts: central query keys (employee-keys.ts),
// the module's invalidation sets, and domain toasts. ESS ("My Workspace")
// hooks live in employee-ess-queries.ts.

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { ApiClientError } from "@/shared/middleware/client-api.client";
import type { CustomFieldDefDTO, CustomFieldValueDTO, DepartmentTreeNodeDTO, EmployeeDTO } from "@/modules/employees/types";
import type { EmployeeDetailDTO } from "@/modules/employees/ui/employee-detail-types";
import type {
  EmployeeHistoryDTO,
  ProfileChangeRequestDTO,
  ProfileCompletenessDTO,
  ProfileSectionSegment,
} from "@/modules/employees/ui/employee-profile-types";
import type { OrgChartDTO, OrgData, OrgKind } from "@/modules/employees/ui/organization/organization-types";
import { employeeKeys } from "./employee-keys";
import type { EmployeeListKeyFilters } from "./employee-keys";
import * as empApi from "./employee-api";
import type {
  CustomFieldValuesInput,
  EmployeeStatusAction,
  ImportEmployeesResult,
  SalaryRevisionWriteBody,
} from "./employee-api";

// ---------- queries ----------

export function useEmployeesList(filters: EmployeeListKeyFilters, { enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: employeeKeys.employeesList(filters),
    queryFn: ({ signal }) => empApi.fetchEmployees(filters, signal),
    enabled,
    placeholderData: keepPreviousData,
  });
}

export function useEmployeeDetail(employeeId: string, { enabled = true }: { enabled?: boolean } = {}) {
  return useQuery<EmployeeDetailDTO>({
    queryKey: employeeKeys.employee(employeeId),
    queryFn: () => empApi.fetchEmployee(employeeId),
    enabled,
  });
}

export function useEmployeeHistory(employeeId: string) {
  return useQuery<EmployeeHistoryDTO[]>({
    queryKey: employeeKeys.employeeHistory(employeeId),
    queryFn: () => empApi.fetchEmployeeHistory(employeeId),
  });
}

export function useProfileCompleteness(employeeId: string, { enabled = true }: { enabled?: boolean } = {}) {
  return useQuery<ProfileCompletenessDTO>({
    queryKey: employeeKeys.employeeCompleteness(employeeId),
    queryFn: () => empApi.fetchProfileCompleteness(employeeId),
    enabled,
  });
}

export function useProfileChangeRequests(employeeId: string, { enabled = true }: { enabled?: boolean } = {}) {
  return useQuery<ProfileChangeRequestDTO[]>({
    queryKey: employeeKeys.profileChangeRequests(employeeId),
    queryFn: () => empApi.fetchProfileChangeRequests(employeeId),
    enabled,
  });
}

export function useDecideProfileChangeRequest(employeeId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, action, note }: { id: string; action: "approve" | "reject"; note?: string }) =>
      empApi.decideProfileChangeRequest(employeeId, id, action, note),
    onSuccess: (data) => {
      toast.success(
        data.status === "APPROVED"
          ? "Profile change approved"
          : data.status === "REJECTED"
            ? "Profile change rejected"
            : "Approval recorded — moved to the next level."
      );
      void qc.invalidateQueries({ queryKey: employeeKeys.profileChangeRequests(employeeId) });
      void qc.invalidateQueries({ queryKey: employeeKeys.employee(employeeId) });
      void qc.invalidateQueries({ queryKey: employeeKeys.employeeCompleteness(employeeId) });
      void qc.invalidateQueries({ queryKey: employeeKeys.employeeHistory(employeeId) });
      void qc.invalidateQueries({ queryKey: ["approvals-inbox"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useProfileSection<T>(employeeId: string, segment: ProfileSectionSegment) {
  return useQuery<T[]>({
    queryKey: employeeKeys.profileSection(employeeId, segment),
    queryFn: () => empApi.fetchProfileSection<T>(employeeId, segment),
  });
}

export function useCustomFieldValues(employeeId: string) {
  return useQuery<CustomFieldValueDTO[]>({
    queryKey: employeeKeys.customFieldValues(employeeId),
    queryFn: () => empApi.fetchCustomFieldValues(employeeId),
  });
}

export function useCustomFieldDefs({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery<CustomFieldDefDTO[]>({
    queryKey: employeeKeys.customFieldDefs(),
    queryFn: empApi.fetchCustomFieldDefs,
    enabled,
  });
}

/** Shared organization payload (departments, designations, teams…). */
export function useOrganization({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery<OrgData>({
    queryKey: employeeKeys.organization(),
    queryFn: empApi.fetchOrganization,
    enabled,
  });
}

export function useOrganizationTree() {
  return useQuery<DepartmentTreeNodeDTO[]>({
    queryKey: employeeKeys.organizationTree(),
    queryFn: empApi.fetchOrganizationTree,
  });
}

export function useOrgChart() {
  return useQuery<OrgChartDTO>({
    queryKey: employeeKeys.orgChart(),
    queryFn: empApi.fetchOrgChart,
  });
}

// ---------- employee mutations ----------

export function useSaveEmployee({
  onSuccess,
}: { onSuccess?: (saved: EmployeeDTO) => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, payload }: { id: string | null; payload: Record<string, unknown> }) =>
      id ? empApi.updateEmployee(id, payload) : empApi.createEmployee(payload),
    onSuccess: (res, vars) => {
      const saved = res.employee;
      toast.success(vars.id ? "Employee updated" : `Employee ${saved.employeeCode} created`);
      void qc.invalidateQueries({ queryKey: employeeKeys.employeesRoot() });
      void qc.invalidateQueries({ queryKey: employeeKeys.employeeRoot() });
      void qc.invalidateQueries({ queryKey: employeeKeys.organization() });
      void qc.invalidateQueries({ queryKey: employeeKeys.orgChart() });
      void qc.invalidateQueries({ queryKey: employeeKeys.overview() });
      onSuccess?.(saved);
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useChangeEmployeeStatus(
  title: string,
  { onSuccess }: { onSuccess?: (employee: EmployeeDTO) => void } = {}
) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, action, exitDate }: { id: string; action: EmployeeStatusAction; exitDate?: string }) =>
      empApi.changeEmployeeStatus(id, action, exitDate),
    onSuccess: (res) => {
      toast.success(`${res.employee.name ?? "Employee"} — ${title.toLowerCase()} completed`);
      void qc.invalidateQueries({ queryKey: employeeKeys.employeesRoot() });
      void qc.invalidateQueries({ queryKey: employeeKeys.employeeRoot() });
      void qc.invalidateQueries({ queryKey: employeeKeys.overview() });
      void qc.invalidateQueries({ queryKey: employeeKeys.orgChart() });
      void qc.invalidateQueries({ queryKey: employeeKeys.onboarding() });
      onSuccess?.(res.employee);
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useResetEmployeePassword({
  onSuccess,
}: { onSuccess?: (tempPassword: string) => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (employeeId: string) => empApi.resetEmployeePassword(employeeId),
    onSuccess: (res) => {
      void qc.invalidateQueries({ queryKey: employeeKeys.employeesRoot() });
      onSuccess?.(res.tempPassword);
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useRehireEmployee({
  onSuccess,
}: { onSuccess?: (created: EmployeeDTO | null) => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, payload }: { id: string; payload: Record<string, unknown> }) =>
      empApi.rehireEmployee(id, payload),
    onSuccess: (created) => {
      toast.success(created ? `Rehired as ${created.employeeCode}` : "Employee rehired");
      void qc.invalidateQueries({ queryKey: employeeKeys.employeesRoot() });
      void qc.invalidateQueries({ queryKey: employeeKeys.employeeRoot() });
      void qc.invalidateQueries({ queryKey: employeeKeys.organization() });
      void qc.invalidateQueries({ queryKey: employeeKeys.orgChart() });
      void qc.invalidateQueries({ queryKey: employeeKeys.overview() });
      onSuccess?.(created);
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useImportEmployees({
  onSuccess,
}: { onSuccess?: (res: ImportEmployeesResult) => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (file: File) => {
      const form = new FormData();
      form.append("file", file);
      return empApi.importEmployees(form);
    },
    onSuccess: (res) => {
      if (res.failed.length === 0) {
        toast.success(`Imported ${res.created} employee${res.created === 1 ? "" : "s"}`);
      } else {
        toast.warning(`${res.created} created, ${res.failed.length} row(s) failed`);
      }
      void qc.invalidateQueries({ queryKey: employeeKeys.employeesRoot() });
      void qc.invalidateQueries({ queryKey: employeeKeys.organization() });
      void qc.invalidateQueries({ queryKey: employeeKeys.overview() });
      onSuccess?.(res);
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useSaveSalaryRevision({ onSuccess }: { onSuccess?: () => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: SalaryRevisionWriteBody) => empApi.saveSalaryRevision(body),
    onSuccess: (_data, vars) => {
      toast.success("Salary revision saved");
      void qc.invalidateQueries({ queryKey: employeeKeys.employee(vars.employeeId) });
      void qc.invalidateQueries({ queryKey: employeeKeys.employeesRoot() });
      onSuccess?.();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useUploadEmployeeDocument({ onSuccess }: { onSuccess?: () => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ form }: { employeeId: string; form: FormData }) => empApi.uploadEmployeeDocument(form),
    onSuccess: (_data, vars) => {
      toast.success("Document uploaded");
      void qc.invalidateQueries({ queryKey: employeeKeys.employee(vars.employeeId) });
      void qc.invalidateQueries({ queryKey: employeeKeys.documents() });
      onSuccess?.();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

// ---------- profile sections + custom fields ----------

/** Shared create/update mutation for one employee profile section. */
export function useProfileSectionMutation(
  employeeId: string,
  segment: ProfileSectionSegment,
  existingId: string | undefined,
  savedMessage: string,
  createdMessage: string,
  onSuccess: () => void
) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (payload: Record<string, unknown>) =>
      empApi.saveProfileSectionEntry(employeeId, segment, existingId, payload),
    onSuccess: () => {
      toast.success(existingId ? savedMessage : createdMessage);
      void qc.invalidateQueries({ queryKey: employeeKeys.profileSection(employeeId, segment) });
      onSuccess();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useDeleteProfileSectionEntry(
  employeeId: string,
  segment: ProfileSectionSegment,
  { onSuccess }: { onSuccess?: () => void } = {}
) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (entry: { id: string; label: string }) =>
      empApi.deleteProfileSectionEntry(employeeId, segment, entry.id),
    onSuccess: (_data, entry) => {
      toast.success(`Deleted "${entry.label}"`);
      void qc.invalidateQueries({ queryKey: employeeKeys.profileSection(employeeId, segment) });
      onSuccess?.();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useSaveCustomFieldValues(
  employeeId: string,
  { onSuccess }: { onSuccess?: () => void } = {}
) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (values: CustomFieldValuesInput) => empApi.saveCustomFieldValues(employeeId, values),
    onSuccess: (data) => {
      toast.success("Custom fields saved");
      qc.setQueryData(employeeKeys.customFieldValues(employeeId), data);
      onSuccess?.();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

// ---------- custom field definitions ----------

export function useSaveCustomFieldDef({ onSuccess }: { onSuccess?: () => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, payload }: { id: string | null; payload: Record<string, unknown> }) =>
      empApi.saveCustomFieldDef(id, payload),
    onSuccess: (_data, vars) => {
      toast.success(vars.id ? "Custom field updated" : "Custom field created");
      void qc.invalidateQueries({ queryKey: employeeKeys.customFieldDefs() });
      onSuccess?.();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useToggleCustomFieldDef() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (vars: { id: string; active: boolean }) =>
      empApi.toggleCustomFieldDef(vars.id, vars.active),
    onSuccess: (_data, vars) => {
      toast.success(vars.active ? "Custom field activated" : "Custom field deactivated");
      void qc.invalidateQueries({ queryKey: employeeKeys.customFieldDefs() });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useDeleteCustomFieldDef({ onSuccess }: { onSuccess?: () => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => empApi.deleteCustomFieldDef(id),
    onSuccess: () => {
      toast.success("Custom field deleted");
      void qc.invalidateQueries({ queryKey: employeeKeys.customFieldDefs() });
      onSuccess?.();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

// ---------- organization entities ----------

export function useSaveOrgEntity(kind: OrgKind, entityId: string | null, onSuccess: () => void) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (payload: Record<string, unknown>) => empApi.saveOrgEntity(kind, entityId, payload),
    onSuccess: () => {
      toast.success(entityId ? "Changes saved" : "Created");
      void qc.invalidateQueries({ queryKey: employeeKeys.organization() });
      void qc.invalidateQueries({ queryKey: employeeKeys.overview() });
      void qc.invalidateQueries({ queryKey: employeeKeys.orgChart() });
      onSuccess();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useDeleteOrgEntity({ onSuccess }: { onSuccess?: () => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ kind, id }: { kind: OrgKind; id: string; name: string }) =>
      empApi.deleteOrgEntity(kind, id),
    onSuccess: (_data, vars) => {
      toast.success(`Deleted "${vars.name}"`);
      void qc.invalidateQueries({ queryKey: employeeKeys.organization() });
      void qc.invalidateQueries({ queryKey: employeeKeys.orgChart() });
      onSuccess?.();
    },
    onError: (err: Error) => {
      if (err instanceof ApiClientError && err.code.endsWith("_IN_USE")) {
        const count = (err.details as { count?: number } | undefined)?.count;
        toast.error(
          count
            ? `${err.message} Reassign ${count} employee${count === 1 ? "" : "s"} before deleting.`
            : err.message
        );
        return;
      }
      toast.error(err.message);
    },
  });
}
