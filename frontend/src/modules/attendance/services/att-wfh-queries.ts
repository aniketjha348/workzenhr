"use client";

// WorkZen HR — Work From Home query + mutation hooks.
//
// Thin React layer over att-wfh-api.ts: keys live in attendanceKeys (wfhRoot /
// wfhRequests / wfhPolicy), decisions invalidate the approvals inbox too so
// the unified Inbox badge reflects the same decision.

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { attendanceKeys, attendanceSharedKeys } from "./att-keys";
import * as wfhApi from "./att-wfh-api";
import type { WfhCreateBody, WfhDecisionAction, WfhListQuery, WfhPolicyPatch } from "./att-wfh-api";

interface SuccessOptions {
  onSuccess?: () => void;
}

export function useWfhRequests(query: WfhListQuery, { enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: attendanceKeys.wfhRequests(query.scope, query.status, query.page),
    queryFn: () => wfhApi.fetchWfhRequests(query),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function useWfhPolicy({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: attendanceKeys.wfhPolicy(),
    queryFn: wfhApi.fetchWfhPolicy,
    staleTime: 60_000,
    enabled,
  });
}

export function useCreateWfhRequest({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: WfhCreateBody) => wfhApi.createWfhRequest(body),
    onSuccess: () => {
      toast.success("Work from home request submitted.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: attendanceKeys.wfhRoot() });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useDecideWfhRequest({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (v: { id: string; action: WfhDecisionAction; note?: string }) =>
      wfhApi.decideWfhRequest(v.id, v.action, v.note),
    onSuccess: (data, vars) => {
      if (vars.action === "cancel") {
        toast.success("Work from home request cancelled.");
      } else if (data.pendingApproval) {
        toast.success("Approval recorded - moved to the next level.");
      } else {
        toast.success(
          vars.action === "approve"
            ? "Work from home request approved."
            : "Work from home request rejected."
        );
      }
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: attendanceKeys.wfhRoot() });
      void qc.invalidateQueries({ queryKey: attendanceSharedKeys.approvalsInbox() });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

export function useUpdateWfhPolicy({ onSuccess }: SuccessOptions = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: WfhPolicyPatch) => wfhApi.updateWfhPolicy(body),
    onSuccess: () => {
      toast.success("Work from home policy saved.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: attendanceKeys.wfhPolicy() });
      void qc.invalidateQueries({ queryKey: attendanceKeys.wfhRoot() });
    },
    onError: (err: Error) => toast.error(err.message),
  });
}
