// WorkZen HR — Approvals endpoints (pure functions, no React).

import { api } from "@/shared/middleware/client-api.client";
import type {
  ApprovalDelegationList,
  ApprovalDelegationOptions,
  ApprovalDelegationRow,
  ApproverOptions,
  CreateApprovalDelegationInput,
  InboxResponse,
  WorkflowRow,
} from "@/modules/approvals/types";

export function fetchApprovalsInbox(signal?: AbortSignal) {
  return api.get<InboxResponse>("/api/v1/tenant/approvals/inbox", signal);
}

export function fetchApprovalWorkflows(signal?: AbortSignal) {
  return api.get<{ rows: WorkflowRow[]; modules: { value: string; label: string }[] }>(
    "/api/v1/tenant/approvals/workflows",
    signal
  );
}

export function fetchApproverOptions(signal?: AbortSignal) {
  return api.get<ApproverOptions>("/api/v1/tenant/approvals/approvers", signal);
}

export function fetchApprovalDelegations(signal?: AbortSignal) {
  return api.get<ApprovalDelegationList>("/api/v1/tenant/approvals/delegations", signal);
}

export function fetchApprovalDelegationOptions(signal?: AbortSignal) {
  return api.get<ApprovalDelegationOptions>("/api/v1/tenant/approvals/delegations/options", signal);
}

export function createApprovalDelegation(input: CreateApprovalDelegationInput) {
  return api.post<ApprovalDelegationRow>("/api/v1/tenant/approvals/delegations", input);
}

export function revokeApprovalDelegation(id: string) {
  return api.del<{ id: string; revoked: boolean }>(
    `/api/v1/tenant/approvals/delegations/${encodeURIComponent(id)}`
  );
}
