"use client";

// WorkZen HR — Approvals query hooks shared by the Approvals page, the ESS
// manager snapshot (#61) and the unified Inbox (#63). One cache = one source
// of truth for "waiting on me".

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { approvalKeys } from "./approval-keys";
import * as approvalApi from "./approval-api";
import type {
  ApprovalDelegationList,
  ApprovalDelegationOptions,
  ApproverOptions,
  CreateApprovalDelegationInput,
  InboxResponse,
  WorkflowRow,
} from "@/modules/approvals/types";

export function useApprovalsInbox({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery<InboxResponse>({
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

// ---------- delegation (out-of-office handover) ----------

export function useApprovalDelegations({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery<ApprovalDelegationList>({
    queryKey: approvalKeys.delegations(),
    queryFn: ({ signal }) => approvalApi.fetchApprovalDelegations(signal),
    enabled,
  });
}

export function useApprovalDelegationOptions({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery<ApprovalDelegationOptions>({
    queryKey: approvalKeys.delegationOptions(),
    queryFn: ({ signal }) => approvalApi.fetchApprovalDelegationOptions(signal),
    enabled,
  });
}

/** Create a handover; refreshes both the delegation list and the Inbox banners. */
export function useCreateApprovalDelegation({ onSuccess }: { onSuccess?: () => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: CreateApprovalDelegationInput) => approvalApi.createApprovalDelegation(input),
    onSuccess: () => {
      toast.success("Delegation saved.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: approvalKeys.delegations() });
      void qc.invalidateQueries({ queryKey: approvalKeys.inbox() });
    },
    onError: (error: Error) => toast.error(error.message),
  });
}

/** Revoke one of my handovers. */
export function useRevokeApprovalDelegation({ onSuccess }: { onSuccess?: () => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => approvalApi.revokeApprovalDelegation(id),
    onSuccess: () => {
      toast.success("Delegation revoked.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: approvalKeys.delegations() });
      void qc.invalidateQueries({ queryKey: approvalKeys.inbox() });
    },
    onError: (error: Error) => toast.error(error.message),
  });
}
