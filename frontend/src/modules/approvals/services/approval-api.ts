// WorkZen HR — Approvals endpoints (pure functions, no React).

import { api } from "@/shared/middleware/client-api.client";
import type { ApproverOptions, InboxRow, WorkflowRow } from "@/modules/approvals/types";

export function fetchApprovalsInbox(signal?: AbortSignal) {
  return api.get<{ rows: InboxRow[] }>("/api/v1/tenant/approvals/inbox", signal);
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
