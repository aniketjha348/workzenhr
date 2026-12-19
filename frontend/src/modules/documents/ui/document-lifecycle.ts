// Documents lifecycle helpers (issue #116) — pure functions shared by the
// version, expiry and signature dialogs. No hooks or browser deps so they can
// be unit-tested directly.

import type { DocumentSignatureSignerDTO, ExpiryBucket } from "../types";

/** Bucket for an expiry distance in days; buckets are non-overlapping. */
export function expiryBucket(daysUntilExpiry: number): ExpiryBucket {
  if (daysUntilExpiry < 0) return "EXPIRED";
  if (daysUntilExpiry <= 7) return "DUE_7";
  if (daysUntilExpiry <= 30) return "DUE_30";
  return "DUE_60";
}

export function expiryBucketLabel(bucket: ExpiryBucket): string {
  switch (bucket) {
    case "EXPIRED":
      return "Expired";
    case "DUE_7":
      return "Due in 7 days";
    case "DUE_30":
      return "Due in 30 days";
    default:
      return "Due in 60 days";
  }
}

/** Human label for envelope status; unknown values are humanized, never hidden. */
export function signatureStatusLabel(status?: string | null): string {
  if (!status) return "Not sent";
  switch (status) {
    case "SENT":
      return "Sent for signature";
    case "SIGNED":
      return "Signed";
    case "DECLINED":
      return "Declined";
    case "VOIDED":
      return "Voided";
    default:
      return status.replace(/_/g, " ").toLowerCase();
  }
}

/** Badge tone for envelope status (maps to the design-system status tones). */
export function signatureTone(status?: string | null): "success" | "warning" | "danger" | "neutral" {
  switch (status) {
    case "SIGNED":
      return "success";
    case "SENT":
      return "warning";
    case "DECLINED":
    case "VOIDED":
      return "danger";
    default:
      return "neutral";
  }
}

/** First signer still pending, in signing order (null when none is left). */
export function nextPendingSigner(
  signers: DocumentSignatureSignerDTO[] | null | undefined
): DocumentSignatureSignerDTO | null {
  const pending = (signers ?? []).filter((s) => s.status === "PENDING");
  if (pending.length === 0) return null;
  return [...pending].sort((a, b) => a.signerOrder - b.signerOrder)[0];
}

/** A letter can be sent for signature once it is issued and has no open envelope. */
export function canSendForSignature(letterStatus: string, signatureStatus?: string | null): boolean {
  return letterStatus === "ISSUED" && (!signatureStatus || signatureStatus === "DECLINED" || signatureStatus === "VOIDED");
}

/** Envelope is still actionable (sign / decline / void). */
export function isOpenEnvelope(status?: string | null): boolean {
  return status === "SENT";
}
