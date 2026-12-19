"use client";

// WorkZen HR — ESS ("My Workspace") query + mutation hooks.
//
// Keys from employee-keys.ts, endpoints from employee-ess-api.ts. The FBP
// plan catalog (payroll:read_all only) reuses payroll's own query key and
// loader so payroll screens and ESS share one cache.

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { ApiClientError } from "@/shared/middleware/client-api.client";
import { isNetworkError } from "@/shared/utils/error-copy";
import { FBP_PLANS_QUERY_KEY, loadFbpPlans } from "@/modules/payroll/ui/fbp-helpers";
import { FBP_PROOFS_LIVE } from "@/modules/payroll/ui/fbp-proofs-shared";
import { employeeKeys } from "./employee-keys";
import * as essApi from "./employee-ess-api";
import type { ProfileChangeRequestDTO } from "@/modules/employees/ui/employee-profile-types";
import type {
  EssFbpAllocationInput,
  EssFbpProofInput,
  EssLeaveRequestInput,
  EssProfileChangeInput,
  EssSummaryDTO,
  EssTaxProofInput,
  EssTaxSubmitInput,
  EssTeamDTO,
} from "./employee-ess-api";

// ---------- queries ----------

export function useEssSummary({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery<EssSummaryDTO>({
    queryKey: employeeKeys.ess(),
    queryFn: essApi.fetchEssSummary,
    enabled,
  });
}

/** MSS team pulse: direct reports, today's attendance, on-leave and pending counts. */
export function useEssTeam({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery<EssTeamDTO>({
    queryKey: employeeKeys.essTeam(),
    queryFn: ({ signal }) => essApi.fetchEssTeam(signal),
    enabled,
  });
}

export function useEssProfileChangeRequests({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery<ProfileChangeRequestDTO[]>({
    queryKey: employeeKeys.essProfileChangeRequests(),
    queryFn: essApi.fetchEssProfileChangeRequests,
    enabled,
  });
}

export function useEssFbpAllocations(financialYear: string, { enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: employeeKeys.essFbpAllocations(financialYear),
    queryFn: () => essApi.fetchEssFbpAllocations(financialYear),
    enabled,
  });
}

export function useEssFbpProofs(financialYear: string, { enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: employeeKeys.essFbpProofs(financialYear),
    queryFn: () => essApi.fetchEssFbpProofs(financialYear),
    enabled: FBP_PROOFS_LIVE && enabled,
  });
}

/** HR FBP plan catalog — only fetched for payroll:read_all (403s otherwise). */
export function useEssFbpPlans({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: FBP_PLANS_QUERY_KEY,
    queryFn: loadFbpPlans,
    enabled,
  });
}

export function useEssTaxCertificates({ enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: employeeKeys.essTaxCertificates(),
    queryFn: essApi.fetchEssTaxCertificates,
    enabled,
  });
}

export function useEssTaxDeclarations(financialYear: string, { enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: employeeKeys.essTaxDeclarations(financialYear),
    queryFn: ({ signal }) => essApi.fetchEssTaxDeclarations(financialYear, signal),
    enabled,
  });
}

export function useEssTaxProofs(financialYear: string, { enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: employeeKeys.essTaxProofs(financialYear),
    queryFn: ({ signal }) => essApi.fetchEssTaxProofs(financialYear, signal),
    enabled,
  });
}

// ---------- mutations ----------

export interface EssPunchVariables {
  action: "check-in" | "check-out";
  location?: { latitude: number; longitude: number; accuracyMeters: number | null } | null;
}

export function useEssPunch({ onSuccess }: { onSuccess?: () => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (variables: EssPunchVariables) => essApi.essPunch(variables.action, variables.location),
    onSuccess: () => {
      toast.success("Recorded");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: employeeKeys.ess() });
    },
    onError: (err: Error) =>
      toast.error(
        isNetworkError(err)
          ? "Couldn't reach the server — check your connection and try again."
          : err.message
      ),
  });
}

/**
 * Quick leave request from My Workspace. Server domain errors
 * (INSUFFICIENT_BALANCE / OVERLAP) map to friendlier copy and are also
 * handed to `onError` so the dialog can show the same message inline.
 */
export function useSubmitEssLeaveRequest({
  onSuccess,
  onError,
}: { onSuccess?: () => void; onError?: (message: string) => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: EssLeaveRequestInput) => essApi.submitEssLeaveRequest(body),
    onSuccess: () => {
      toast.success("Leave request submitted for approval");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: employeeKeys.ess() });
    },
    onError: (err: Error) => {
      let msg = err.message;
      if (err instanceof ApiClientError) {
        if (err.code === "INSUFFICIENT_BALANCE") {
          msg = "Not enough leave balance for this request.";
        } else if (err.code === "OVERLAP") {
          msg = "You already have a pending or approved leave request overlapping these dates.";
        }
      }
      onError?.(msg);
      toast.error(msg);
    },
  });
}

/** ESS profile change: propose edits (HR approves) and withdraw a pending one. */
export function useCreateEssProfileChangeRequest({ onSuccess }: { onSuccess?: () => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: EssProfileChangeInput) => essApi.createEssProfileChangeRequest(body),
    onSuccess: () => {
      toast.success("Profile change sent to HR for approval");
      void qc.invalidateQueries({ queryKey: employeeKeys.essProfileChangeRequests() });
      onSuccess?.();
    },
    onError: (e: Error) => toast.error(e.message),
  });
}

export function useCancelEssProfileChangeRequest() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => essApi.cancelEssProfileChangeRequest(id),
    onSuccess: () => {
      toast.success("Profile change request withdrawn");
      void qc.invalidateQueries({ queryKey: employeeKeys.essProfileChangeRequests() });
    },
    onError: (e: Error) => toast.error(e.message),
  });
}

/** Save one FBP head's monthly amount; refetches allocations on success. */
export function useSaveEssFbpAllocation({
  onSuccess,
}: { onSuccess?: (variables: EssFbpAllocationInput) => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: EssFbpAllocationInput) => essApi.saveEssFbpAllocation(body),
    onSuccess: (_data, vars) => {
      toast.success("FBP choice saved.");
      void qc.invalidateQueries({ queryKey: employeeKeys.essFbpAllocationsRoot() });
      onSuccess?.(vars);
    },
    // Server 400s (over limit, restrict-override, inactive plan) verbatim.
    onError: (e: Error) => toast.error(e.message),
  });
}

export function useSubmitEssFbpProof({ onSuccess }: { onSuccess?: () => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ resubmit: _resubmit, ...body }: EssFbpProofInput & { resubmit: boolean }) =>
      essApi.submitEssFbpProof(body),
    onSuccess: (_data, vars) => {
      toast.success(vars.resubmit ? "Proof resubmitted." : "Proof submitted for review.");
      onSuccess?.();
      void qc.invalidateQueries({ queryKey: employeeKeys.essFbpProofsRoot() });
      void qc.invalidateQueries({ queryKey: employeeKeys.essFbpAllocationsRoot() });
    },
    onError: (e: Error) => toast.error(e.message),
  });
}

export function useDownloadEssTaxCertificate() {
  return useMutation({
    mutationFn: ({ id, fileName }: { id: string; fileName: string }) =>
      essApi.downloadEssTaxCertificate(id, fileName),
    onError: (e: Error) =>
      toast.error(e instanceof ApiClientError ? e.message : "Download failed."),
  });
}

export function useSubmitEssTaxDeclarations({ onSuccess }: { onSuccess?: () => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: EssTaxSubmitInput) => essApi.submitEssTaxDeclarations(body),
    onSuccess: () => {
      toast.success("Declaration submitted for payroll review");
      void qc.invalidateQueries({ queryKey: employeeKeys.essTaxDeclarationsRoot() });
      void qc.invalidateQueries({ queryKey: employeeKeys.essTaxProofsRoot() });
      onSuccess?.();
    },
    onError: (e: Error) => toast.error(e.message),
  });
}

export function useAddEssTaxProof({ onSuccess }: { onSuccess?: () => void } = {}) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: EssTaxProofInput) => essApi.addEssTaxProof(body),
    onSuccess: () => {
      toast.success("Proof added");
      void qc.invalidateQueries({ queryKey: employeeKeys.essTaxDeclarationsRoot() });
      void qc.invalidateQueries({ queryKey: employeeKeys.essTaxProofsRoot() });
      onSuccess?.();
    },
    onError: (e: Error) => toast.error(e.message),
  });
}
