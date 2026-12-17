// WorkZen HR — Work From Home endpoints (pure functions, no React).
//
// Mirrors backend WfhController (/api/v1/tenant/attendance/wfh): request list,
// create, decide/cancel, tenant policy read/update. Query hooks live in
// att-wfh-queries.ts and reuse the attendance module key root.

import { api } from "@/shared/middleware/client-api.client";

export type WfhStatus = "PENDING" | "APPROVED" | "REJECTED" | "CANCELLED";
export type WfhDecisionAction = "approve" | "reject" | "cancel";

export interface WfhPolicyDTO {
  enabled: boolean;
  maxDaysPerRequest: number;
  maxDaysPerMonth: number;
  minNoticeDays: number;
  allowHalfDay: boolean;
  requireReason: boolean;
}

export interface WfhRequestDTO {
  id: string;
  tenantId: string;
  employeeId: string;
  employeeName: string | null;
  startDate: string;
  endDate: string;
  /** Working-day count as a decimal string/number (e.g. 0.5 for a half day). */
  days: number | string;
  halfDay: boolean;
  reason: string | null;
  status: WfhStatus;
  approverEmail: string | null;
  reviewNote: string | null;
  decidedAt: string | null;
  createdAt: string | null;
  updatedAt: string | null;
}

export interface WfhListResponse {
  rows: WfhRequestDTO[];
  total: number;
  page: number;
  pageSize: number;
}

export interface WfhDecisionResponse {
  request: WfhRequestDTO;
  pendingApproval: boolean;
  nextLevel: number | null;
}

export interface WfhListQuery {
  scope: "mine" | "all";
  status: string;
  page: number;
  pageSize: number;
}

export interface WfhCreateBody {
  startDate: string;
  endDate: string;
  halfDay?: boolean;
  reason?: string;
}

export interface WfhPolicyPatch {
  enabled?: boolean;
  maxDaysPerRequest?: number;
  maxDaysPerMonth?: number;
  minNoticeDays?: number;
  allowHalfDay?: boolean;
  requireReason?: boolean;
}

export function fetchWfhRequests(q: WfhListQuery) {
  const params = new URLSearchParams({
    scope: q.scope,
    page: String(q.page),
    pageSize: String(q.pageSize),
  });
  if (q.status && q.status !== "ALL") {
    params.set("status", q.status);
  }
  return api.get<WfhListResponse>(`/api/v1/tenant/attendance/wfh/requests?${params.toString()}`);
}

export function createWfhRequest(body: WfhCreateBody) {
  return api.post<{ request: WfhRequestDTO }>("/api/v1/tenant/attendance/wfh/requests", {
    startDate: body.startDate,
    endDate: body.endDate,
    halfDay: Boolean(body.halfDay),
    reason: body.reason?.trim() ? body.reason.trim() : null,
  });
}

export function decideWfhRequest(id: string, action: WfhDecisionAction, note?: string) {
  return api.patch<WfhDecisionResponse>(`/api/v1/tenant/attendance/wfh/requests/${id}`, {
    action,
    note: note?.trim() ? note.trim() : null,
  });
}

export function fetchWfhPolicy() {
  return api.get<{ policy: WfhPolicyDTO }>("/api/v1/tenant/attendance/wfh/policy");
}

export function updateWfhPolicy(body: WfhPolicyPatch) {
  return api.put<{ policy: WfhPolicyDTO }>("/api/v1/tenant/attendance/wfh/policy", body);
}
