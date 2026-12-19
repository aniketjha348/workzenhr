"use client";

// Payroll — FBP proof submission/review building blocks (slice F11).
// Employee claims on reimbursement heads and the HR review queue.
//
// CONTRACT (landed slice T1, verified against `FbpProofController` +
// `FbpProofServiceImpl` + `V28__fbp_proofs.sql` at F11 finish):
//   GET  /api/v1/tenant/payroll/fbp-proofs/me?financialYear=   (own proofs)
//   POST /api/v1/tenant/payroll/fbp-proofs/me
//        {planId,componentId,claimedAmount,financialYear}     (submit/resubmit;
//        PENDING edits in place, REJECTED -> PENDING, APPROVED -> 409)
//   GET  /api/v1/tenant/payroll/fbp-proofs?employeeId=&financialYear=&status=
//        (HR queue, payroll:read_all) -> bare FbpProofResponse[]
//   POST /api/v1/tenant/payroll/fbp-proofs/{id}/approve
//        {approvedAmount?,reviewNote?}                        (payroll:process;
//        approved null = full claimed; must be > 0 and <= claimed)
//   POST /api/v1/tenant/payroll/fbp-proofs/{id}/reject
//        {approvedAmount?,reviewNote?}                        (payroll:process)
// Amounts are full-month. Response reading stays alias-tolerant
// (`normalizeFbpProof`, `readAllocationProof`) as a safety net, but
// the canonical field names are the landed DTO's.

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { EmployeeFbpAllocationDTO, FbpProofDTO } from "@/modules/payroll/types";
import { fmtDate, inr } from "@/shared/utils/format";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { MutButton } from "@/components/shared/MutButton";
import { FormDialog } from "@/components/shared/FormDialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  ESS_FBP_PROOFS_QUERY_KEY,
  FBP_PROOFS_LIVE, FBP_PROOF_APPROVE_PATH, FBP_PROOF_LIST_PATH, FBP_PROOF_REJECT_PATH,
  FBP_PROOFS_QUERY_KEY, FbpProofStatusBadge, normalizeFbpProofList, normalizeProofStatus,
  proofStatusLabel,
} from "./fbp-proofs-shared";



// ------------------------------------------------------------------
// HR queue data (landed T1 contract — see header)
// ------------------------------------------------------------------

export interface FbpProofReviewInput {
  proofId: string;
  decision: "APPROVE" | "REJECT";
  approvedAmount: number | null;
  note: string | null;
}

/** HR queue filters (slice F14): forwarded verbatim as the landed T1
 *  query params (`employeeId`/`financialYear`/`status`, all optional on
 *  `GET /fbp-proofs`). Empty/whitespace values are omitted (= no filter). */
export interface FbpProofQueueFilters {
  employeeId?: string;
  financialYear?: string;
  status?: string;
}

/** Lifecycle values accepted by the `status` query param (T1). */
export const FBP_PROOF_STATUSES = ["PENDING", "APPROVED", "REJECTED"] as const;

export function useFbpProofQueue(filters: FbpProofQueueFilters = {}) {
  const qc = useQueryClient();
  const employeeId = filters.employeeId?.trim() ?? "";
  const financialYear = filters.financialYear?.trim() ?? "";
  const status = filters.status?.trim() ?? "";
  const params = new URLSearchParams();
  if (employeeId) params.set("employeeId", employeeId);
  if (financialYear) params.set("financialYear", financialYear);
  if (status) params.set("status", status);
  const qs = params.toString();

  const proofsQ = useQuery({
    // Filter values ride the key so each combination caches separately;
    // the review mutation's prefix invalidation (base key) still reaches
    // every filtered variant.
    queryKey: [...FBP_PROOFS_QUERY_KEY, employeeId, financialYear, status],
    queryFn: async () =>
      normalizeFbpProofList(
        await api.get<unknown>(qs ? `${FBP_PROOF_LIST_PATH}?${qs}` : FBP_PROOF_LIST_PATH),
      ),
    enabled: FBP_PROOFS_LIVE,
  });

  const reviewMutation = useMutation({
    mutationFn: async (input: FbpProofReviewInput) => {
      // Landed T1 shape: POST .../{id}/approve|reject with
      // `FbpProofReviewRequest {approvedAmount, reviewNote}`.
      const path = input.decision === "APPROVE"
        ? FBP_PROOF_APPROVE_PATH(input.proofId)
        : FBP_PROOF_REJECT_PATH(input.proofId);
      return api.post(path, {
        approvedAmount: input.approvedAmount,
        reviewNote: input.note,
      });
    },
    onSuccess: (_res, vars) => {
      toast.success(vars.decision === "APPROVE" ? "Proof approved." : "Proof rejected.");
      void qc.invalidateQueries({ queryKey: FBP_PROOFS_QUERY_KEY });
      void qc.invalidateQueries({ queryKey: ["ess", "fbp-allocations"] });
      void qc.invalidateQueries({ queryKey: ESS_FBP_PROOFS_QUERY_KEY });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  return {
    proofs: proofsQ.data ?? [],
    isLoading: proofsQ.isLoading,
    isError: proofsQ.isError,
    refetch: () => void proofsQ.refetch(),
    review: (input: FbpProofReviewInput, onSuccess?: () => void) =>
      reviewMutation.mutate(input, { onSuccess }),
    reviewing: reviewMutation.isPending,
  };
}

// ------------------------------------------------------------------
// HR review queue UI
// ------------------------------------------------------------------

const proofRowKey = (p: FbpProofDTO) => p.id;

function proofHeadLabel(p: FbpProofDTO): string {
  return p.componentLabel ?? p.componentKey ?? p.componentId ?? "—";
}

export function FbpProofReviewSection({
  proofs,
  loading,
  error,
  onRetry,
  canProcess,
  submitting,
  onReview,
  employeeLabel,
}: {
  proofs: FbpProofDTO[];
  loading: boolean;
  error: boolean;
  onRetry: () => void;
  canProcess: boolean;
  submitting: boolean;
  onReview: (input: FbpProofReviewInput, onSuccess?: () => void) => void;
  /** Resolves employeeId -> display label (the landed DTO carries no
   *  employee name; FbpTab supplies its options map). */
  employeeLabel?: (employeeId: string) => string | undefined;
}) {
  const [reviewing, setReviewing] = useState<FbpProofDTO | null>(null);

  const columns = useMemo<Column<FbpProofDTO>[]>(() => {
    const cols: Column<FbpProofDTO>[] = [
      {
        key: "employee",
        header: "Employee",
        render: (p) => (
          <span className="font-medium">
            {p.employeeName ??
              (p.employeeId ? employeeLabel?.(p.employeeId) : undefined) ??
              p.employeeId ??
              "—"}
            {p.employeeCode ? (
              <span className="text-muted-foreground"> ({p.employeeCode})</span>
            ) : null}
          </span>
        ),
      },
      { key: "head", header: "Head", render: (p) => proofHeadLabel(p) },
      {
        key: "financialYear",
        header: "FY",
        render: (p) => <span className="text-muted-foreground">{p.financialYear ?? "—"}</span>,
      },
      {
        key: "claimedAmount",
        header: "Claimed",
        render: (p) => (
          <span className="font-medium tabular-nums">
            {p.claimedAmount != null ? inr(p.claimedAmount) : "—"}
          </span>
        ),
      },
      {
        key: "status",
        header: "Status",
        render: (p) => (
          <span className="inline-flex flex-wrap items-center gap-1.5">
            <FbpProofStatusBadge status={p.status} />
            {normalizeProofStatus(p.status) === "APPROVED" && p.approvedAmount != null && (
              <span className="text-xs tabular-nums text-muted-foreground">
                approved {inr(p.approvedAmount)}
              </span>
            )}
          </span>
        ),
      },
      {
        key: "submittedAt",
        header: "Submitted",
        render: (p) => {
          const d = p.submittedAt ?? p.createdAt;
          return (
            <span className="text-muted-foreground">{d ? fmtDate(d.slice(0, 10)) : "—"}</span>
          );
        },
      },
    ];
    if (canProcess) {
      cols.push({
        key: "actions",
        header: "",
        className: "w-28 text-right",
        render: (p) =>
          normalizeProofStatus(p.status) === "PENDING" ? (
            <Button
              variant="outline"
              size="sm"
              className="h-7"
              disabled={submitting || !FBP_PROOFS_LIVE}
              title={FBP_PROOFS_LIVE ? undefined : "Proof review opens once the backend proof endpoints are live"}
              onClick={() => setReviewing(p)}
            >
              Review
            </Button>
          ) : (
            <span className="text-xs text-muted-foreground">—</span>
          ),
      });
    }
    return cols;
  }, [canProcess, submitting, employeeLabel]);

  return (
    <div className="space-y-4">
      <DataTable
        columns={columns}
        rows={proofs}
        loading={loading}
        error={error}
        onRetry={onRetry}
        rowKey={proofRowKey}
        compact
        emptyTitle="No FBP proofs awaiting review"
        emptyDescription="Reimbursement-head proofs submitted by employees will appear here for approval."
      />
      <FbpProofReviewDialog
        proof={reviewing}
        employeeLabel={employeeLabel}
        canProcess={canProcess}
        submitting={submitting}
        onOpenChange={(open) => {
          if (!open) setReviewing(null);
        }}
        onApprove={(proof, approvedAmount, note) =>
          onReview(
            { proofId: proof.id, decision: "APPROVE", approvedAmount, note },
            () => setReviewing(null),
          )
        }
        onReject={(proof, note) =>
          onReview(
            { proofId: proof.id, decision: "REJECT", approvedAmount: null, note },
            () => setReviewing(null),
          )
        }
      />
    </div>
  );
}

function FbpProofReviewDialog({
  proof,
  employeeLabel,
  canProcess,
  submitting,
  onOpenChange,
  onApprove,
  onReject,
}: {
  proof: FbpProofDTO | null;
  employeeLabel?: (employeeId: string) => string | undefined;
  canProcess: boolean;
  submitting: boolean;
  onOpenChange: (open: boolean) => void;
  onApprove: (proof: FbpProofDTO, approvedAmount: number, note: string | null) => void;
  onReject: (proof: FbpProofDTO, note: string) => void;
}) {
  const [approvedRaw, setApprovedRaw] = useState("");
  const [note, setNote] = useState("");

  // Re-seed per proof (guarded render-phase reseed, FbpTab dialog pattern).
  const seedKey = proof ? proof.id : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  // Dirty baseline for the discard guard: the seeded review values.
  const [baseline, setBaseline] = useState("");
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null && proof) {
      const seededApproved = proof.claimedAmount != null ? String(proof.claimedAmount) : "";
      setApprovedRaw(seededApproved);
      setNote("");
      setBaseline(JSON.stringify({ approvedRaw: seededApproved, note: "" }));
    }
  }
  const dirty = baseline !== "" && JSON.stringify({ approvedRaw, note }) !== baseline;

  const approved = Number(approvedRaw);
  const approvedEntered = approvedRaw.trim() !== "";
  const approvedValid = approvedEntered && Number.isFinite(approved) && approved > 0;
  const claimed = proof?.claimedAmount ?? null;
  const allocated = proof?.allocatedMonthly ?? null;
  // V28 pins approved > 0 and <= claimed (DB CHECK + service 400), so
  // exceeding the claim blocks Approve here; the allocation comparison
  // is only a soft client hint (the server applies the proof cap).
  const overClaimed = !!(proof && approvedValid && claimed != null && approved > claimed);
  const capWarning = overClaimed
    ? `Exceeds the claimed ${inr(claimed ?? 0)} — the approved amount cannot exceed what was claimed.`
    : proof && approvedValid && allocated != null && approved > allocated
      ? `Exceeds the allocated ${inr(allocated)}/month for this head — payroll may cap the exempt amount at the allocation.`
      : null;
  const noteTrimmed = note.trim();

  return (
    <FormDialog
      open={proof !== null}
      onOpenChange={onOpenChange}
      title="Review FBP proof"
      description={
        proof
          ? `${proof.employeeName ?? (proof.employeeId ? employeeLabel?.(proof.employeeId) : undefined) ?? proof.employeeId ?? "Employee"} · ${proofHeadLabel(proof)}` +
            `${proof.financialYear ? ` · FY ${proof.financialYear}` : ""} · claimed ` +
            `${proof.claimedAmount != null ? inr(proof.claimedAmount) : "—"}.`
          : ""
      }
      maxWidth="md"
      dirty={dirty}
      submitting={submitting}
      footer={null}
      onSubmit={() => {
        if (proof && canProcess && approvedValid && !overClaimed) {
          onApprove(proof, approved, noteTrimmed || null);
        }
      }}
    >
        {proof && (
          <div className="space-y-4">
            <div className="space-y-1.5">
              <Label htmlFor="fbp-proof-approved">Approved amount (₹)</Label>
              <Input
                id="fbp-proof-approved"
                type="number"
                min={0.01}
                step="any"
                value={approvedRaw}
                onChange={(e) => setApprovedRaw(e.target.value)}
                placeholder={proof.claimedAmount != null ? String(proof.claimedAmount) : "0"}
              />
              <p className="text-xs text-muted-foreground">
                Defaults to the claimed amount
                {allocated != null ? `; allocated ${inr(allocated)}/month for this head.` : "."}
              </p>
              {capWarning && (
                <p className="text-xs text-warning dark:text-warning">{capWarning}</p>
              )}
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="fbp-proof-note">Review note</Label>
              <Input
                id="fbp-proof-note"
                value={note}
                onChange={(e) => setNote(e.target.value)}
                placeholder="Required when rejecting; optional when approving"
              />
            </div>
          </div>
        )}
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <Button
            type="button"
            variant="outline"
            className="text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
            disabled={!proof || !canProcess || submitting || noteTrimmed === ""}
            onClick={() => {
              if (proof) onReject(proof, noteTrimmed);
            }}
          >
            Reject
          </Button>
          <FormDialog.Submit disabled={!proof || !canProcess || !approvedValid || overClaimed}>
            Approve
          </FormDialog.Submit>
        </FormDialog.Footer>
    </FormDialog>
  );
}
