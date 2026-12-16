"use client";

// FBP proof contract shared by the payroll review queue (FbpProofs), the ESS
// card (EssFbpCard) and the FBP tab. Split out so ESS imports a small, stable
// module instead of the whole payroll review UI.
import type { EmployeeFbpAllocationDTO, FbpProofDTO } from "@/modules/payroll/types";
import { Badge } from "@/components/ui/badge";

/** Landed T1 endpoints (`FbpProofController`). `FBP_PROOFS_LIVE` gates
 *  every query/mutation as a single kill switch. */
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
