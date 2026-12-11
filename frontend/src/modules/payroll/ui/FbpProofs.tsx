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
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

/** Landed T1 endpoints (`FbpProofController`). `FBP_PROOFS_LIVE` gates
 *  every query/mutation below as a single kill switch. */
export const FBP_PROOFS_LIVE = true;
export const FBP_PROOF_LIST_PATH = "/api/v1/tenant/payroll/fbp-proofs";
export const FBP_PROOF_APPROVE_PATH = (proofId: string) =>
  `/api/v1/tenant/payroll/fbp-proofs/${proofId}/approve`;
export const FBP_PROOF_REJECT_PATH = (proofId: string) =>
  `/api/v1/tenant/payroll/fbp-proofs/${proofId}/reject`;
export const FBP_PROOF_SUBMIT_PATH = "/api/v1/tenant/payroll/fbp-proofs/me";
export const FBP_PROOF_ME_LIST_PATH = "/api/v1/tenant/payroll/fbp-proofs/me";

export const FBP_PROOFS_QUERY_KEY = ["payroll", "fbp-proofs"] as const;
export const ESS_FBP_PROOFS_QUERY_KEY = ["ess", "fbp-proofs"] as const;

// ------------------------------------------------------------------
// Tolerant field readers (alias names the landed DTO might carry)
// ------------------------------------------------------------------

function asRecord(value: unknown): Record<string, unknown> | null {
  return value && typeof value === "object" && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : null;
}

function strField(rec: Record<string, unknown>, keys: string[]): string | null {
  for (const key of keys) {
    const v = rec[key];
    if (typeof v === "string" && v.trim() !== "") return v;
  }
  return null;
}

function numField(rec: Record<string, unknown>, keys: string[]): number | null {
  for (const key of keys) {
    const v = rec[key];
    const n = typeof v === "number" ? v : typeof v === "string" ? Number(v) : NaN;
    if (Number.isFinite(n)) return n;
  }
  return null;
}

function boolField(rec: Record<string, unknown>, keys: string[]): boolean | null {
  for (const key of keys) {
    if (typeof rec[key] === "boolean") return rec[key] as boolean;
  }
  return null;
}

/** Maps a raw proof status onto the display lifecycle used by the UI. */
export function normalizeProofStatus(raw: string | null | undefined): string {
  const s = (raw ?? "").trim().toUpperCase();
  if (s === "SUBMITTED") return "PENDING";
  if (s === "VERIFIED") return "APPROVED";
  return s || "PENDING";
}

/** Normalizes one raw proof row (any landed alias shape) or null. */
export function normalizeFbpProof(raw: unknown): FbpProofDTO | null {
  const rec = asRecord(raw);
  if (!rec) return null;
  const id = strField(rec, ["id", "proofId"]);
  if (!id) return null;
  const head = asRecord(rec.component) ?? asRecord(rec.head);
  return {
    id,
    employeeId: strField(rec, ["employeeId", "employee_id"]),
    employeeName: strField(rec, ["employeeName", "name"]),
    employeeCode: strField(rec, ["employeeCode", "code"]),
    allocationId: strField(rec, ["allocationId", "fbpAllocationId"]),
    planId: strField(rec, ["planId", "fbpPlanId"]),
    componentId: strField(rec, ["componentId"]) ?? (head ? strField(head, ["id", "componentId"]) : null),
    componentKey:
      strField(rec, ["componentKey", "headKey", "key"]) ??
      (head ? strField(head, ["key", "componentKey", "name"]) : null),
    componentLabel: strField(rec, ["componentLabel", "headLabel", "label"]),
    category: strField(rec, ["category"]) ?? (head ? strField(head, ["category"]) : null),
    financialYear: strField(rec, ["financialYear", "fy"]),
    claimedAmount: numField(rec, ["claimedAmount", "amountClaimed", "proofAmount", "amount"]),
    approvedAmount: numField(rec, ["approvedAmount", "approvedProofAmount"]),
    allocatedMonthly: numField(rec, ["allocatedMonthly", "monthlyAmount", "allocatedAmount"]),
    status: normalizeProofStatus(strField(rec, ["status"])),
    reviewNote: strField(rec, ["reviewNote", "reviewerNote", "proofReviewNote", "note"]),
    submittedAt: strField(rec, ["submittedAt"]),
    reviewedAt: strField(rec, ["reviewedAt"]),
    createdAt: strField(rec, ["createdAt"]),
    updatedAt: strField(rec, ["updatedAt"]),
  };
}

/** Tolerates bare arrays and `{rows}` / `{proofs}` envelopes. */
export function normalizeFbpProofList(payload: unknown): FbpProofDTO[] {
  const rec = asRecord(payload);
  const list = Array.isArray(payload)
    ? payload
    : Array.isArray(rec?.rows)
      ? (rec.rows as unknown[])
      : Array.isArray(rec?.proofs)
        ? (rec.proofs as unknown[])
        : null;
  if (!list) return [];
  return list
    .map(normalizeFbpProof)
    .filter((p): p is FbpProofDTO => p !== null);
}

export interface AllocationProofInfo {
  /** Explicit requirement flag, or a proof already exists for the head. */
  hasProofSignal: boolean;
  status: string | null;
  claimedAmount: number | null;
  approvedAmount: number | null;
  reviewNote: string | null;
}

/**
 * Reads proof state off an allocation DTO, tolerating flat alias fields
 * and a nested `proof`/`fbpProof` object. `hasProofSignal` is true when
 * the DTO marks the head proof-required or carries any proof status —
 * the ESS card also treats a known REIMBURSEMENT category as required.
 */
export function readAllocationProof(allocation: EmployeeFbpAllocationDTO): AllocationProofInfo {
  const rec = (allocation ?? {}) as unknown as Record<string, unknown>;
  const nested = asRecord(rec.proof) ?? asRecord(rec.fbpProof) ?? asRecord(rec.latestProof);
  const required =
    boolField(rec, ["proofRequired", "requiresProof", "proof_required"]) ??
    (nested ? boolField(nested, ["proofRequired", "requiresProof"]) : null);
  const pick = (keys: string[]) =>
    strField(rec, keys) ?? (nested ? strField(nested, keys) : null);
  const pickNum = (keys: string[]) =>
    numField(rec, keys) ?? (nested ? numField(nested, keys) : null);
  const rawStatus = pick(["proofStatus", "fbpProofStatus", "status"]);
  const knownStatus = rawStatus && /PENDING|APPROVED|REJECTED|SUBMITTED|VERIFIED/i.test(rawStatus)
    ? normalizeProofStatus(rawStatus)
    : null;
  return {
    hasProofSignal: required === true || knownStatus !== null || nested !== null,
    status: knownStatus,
    claimedAmount: pickNum(["proofClaimedAmount", "claimedAmount", "proofAmount"]),
    approvedAmount: pickNum(["proofApprovedAmount", "approvedAmount"]),
    reviewNote: pick(["proofReviewNote", "reviewerNote", "reviewNote"]),
  };
}

/** Reimbursement heads are the FBP heads that carry a proof requirement. */
export function isReimbursementHead(category: string | null | undefined): boolean {
  return (category ?? "").trim().toUpperCase() === "REIMBURSEMENT";
}

export function proofStatusLabel(status: string | null | undefined): string {
  switch (normalizeProofStatus(status)) {
    case "APPROVED":
      return "Approved";
    case "REJECTED":
      return "Rejected";
    case "PENDING":
      return "Pending review";
    default:
      return status ? status : "—";
  }
}

export function FbpProofStatusBadge({ status }: { status: string | null | undefined }) {
  const s = normalizeProofStatus(status);
  if (s === "APPROVED") {
    return (
      <Badge variant="outline" className="bg-success-subtle text-success dark:bg-success-subtle dark:text-success">
        Approved
      </Badge>
    );
  }
  if (s === "REJECTED") {
    return (
      <Badge variant="outline" className="bg-danger-subtle text-danger dark:bg-danger-subtle dark:text-danger">
        Rejected
      </Badge>
    );
  }
  return (
    <Badge variant="outline" className="bg-warning-subtle text-warning dark:bg-warning-subtle dark:text-warning">
      Pending review
    </Badge>
  );
}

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
    },
    onError: (err: Error) => toast.error(err.message),
  });

  return {
    proofs: proofsQ.data ?? [],
    isLoading: proofsQ.isLoading,
    isError: proofsQ.isError,
    refetch: () => void proofsQ.refetch(),
    review: (input: FbpProofReviewInput) => reviewMutation.mutate(input),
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
  onReview: (input: FbpProofReviewInput) => void;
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
          onReview({ proofId: proof.id, decision: "APPROVE", approvedAmount, note })
        }
        onReject={(proof, note) =>
          onReview({ proofId: proof.id, decision: "REJECT", approvedAmount: null, note })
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
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null && proof) {
      setApprovedRaw(proof.claimedAmount != null ? String(proof.claimedAmount) : "");
      setNote("");
    }
  }

  const approved = Number(approvedRaw);
  const approvedEntered = approvedRaw.trim() !== "";
  const approvedValid = approvedEntered && Number.isFinite(approved) && approved >= 0;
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
    <Dialog open={proof !== null} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Review FBP proof</DialogTitle>
          <DialogDescription>
            {proof
              ? `${proof.employeeName ?? (proof.employeeId ? employeeLabel?.(proof.employeeId) : undefined) ?? proof.employeeId ?? "Employee"} · ${proofHeadLabel(proof)}` +
                `${proof.financialYear ? ` · FY ${proof.financialYear}` : ""} · claimed ` +
                `${proof.claimedAmount != null ? inr(proof.claimedAmount) : "—"}.`
              : ""}
          </DialogDescription>
        </DialogHeader>
        {proof && (
          <div className="space-y-4">
            <div className="space-y-1.5">
              <Label htmlFor="fbp-proof-approved">Approved amount (₹)</Label>
              <Input
                id="fbp-proof-approved"
                type="number"
                min={0}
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
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <Button
            variant="outline"
            className="text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
            disabled={!proof || !canProcess || submitting || noteTrimmed === ""}
            onClick={() => {
              if (proof) onReject(proof, noteTrimmed);
            }}
          >
            Reject
          </Button>
          <MutButton
            loading={submitting}
            disabled={!proof || !canProcess || !approvedValid || overClaimed}
            onClick={() => {
              if (proof) onApprove(proof, approved, noteTrimmed || null);
            }}
          >
            Approve
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
