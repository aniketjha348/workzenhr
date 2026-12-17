"use client";

// WorkZen HR — Approvals query hooks shared by the Approvals page, the ESS
// manager snapshot (#61) and the unified Inbox (#63). One cache = one source
// of truth for "waiting on me".

import { useQuery } from "@tanstack/react-query";
import { approvalKeys } from "./approval-keys";
import * as approvalApi from "./approval-api";
import type { ApproverOptions, InboxRow, WorkflowRow } from "@/modules/approvals/types";

export function useApprovalsInbox({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery<{ rows: InboxRow[] }>({
    queryKey: approvalKeys.inbox(),
    queryFn: ({ signal }) => approvalApi.fetchApprovalsInbox(signal),
    enabled,
  });
}

export function useApprovalWorkflows({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery<{ rows: WorkflowRow[]; modules: { value: string; label: string }[] }>({
    queryKey: approvalKeys.workflows(),
    queryFn: ({ signal }) => approvalApi.fetchApprovalWorkflows(signal),
    enabled,
  });
}

export function useApproverOptions({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery<ApproverOptions>({
    queryKey: approvalKeys.approvers(),
    queryFn: ({ signal }) => approvalApi.fetchApproverOptions(signal),
    enabled,
  });
}

/** Permissions that let a user decide requests in the approvals inbox. */
const APPROVER_PERMISSIONS = [
  "approvals:manage",
  "leave:approve",
  "expenses:approve",
  "attendance:approve_corrections",
  "payroll:approve",
] as const;

/** Whether the user holds any approver capability (manager-only widgets/inbox). */
export function canApproveAny(permissions: string[]): boolean {
  if (permissions.includes("*")) return true;
  return APPROVER_PERMISSIONS.some((perm) => permissions.includes(perm));
}
