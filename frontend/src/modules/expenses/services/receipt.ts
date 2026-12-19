// Expenses module -- receipt preview helpers (issue #115).
//
// The receipt GET endpoint streams inline bytes behind the claim read rules,
// so the browser fetches it with cookies and renders the blob locally. Only
// PDF/PNG/JPEG/WebP are accepted by the backend; anything else degrades to a
// plain "open" affordance instead of an inline viewer.
import type { ExpenseClaimDTO } from "@/modules/expenses/types";

export type ReceiptKind = "image" | "pdf" | "other";

/** File input accept list matching the backend's sniffed formats. */
export const RECEIPT_ACCEPT = ".pdf,.png,.jpg,.jpeg,.webp";
export const RECEIPT_MAX_BYTES = 5 * 1024 * 1024;

const IMAGE_EXTENSIONS = /\.(png|jpe?g|webp)$/i;

/** Classifies a receipt for the previewer from its mime type (falling back to the name). */
export function receiptKind(mime: string | null | undefined, name?: string | null): ReceiptKind {
  const normalized = (mime ?? "").toLowerCase();
  if (normalized === "application/pdf") return "pdf";
  if (normalized.startsWith("image/") && normalized !== "image/svg+xml") return "image";
  if (!normalized && name) {
    if (/\.pdf$/i.test(name)) return "pdf";
    if (IMAGE_EXTENSIONS.test(name)) return "image";
  }
  return "other";
}

/** True when the browser can show the receipt without downloading it. */
export function canPreviewReceipt(claim: Pick<ExpenseClaimDTO, "hasReceipt" | "receiptMime" | "receiptName">): boolean {
  if (!claim.hasReceipt) return false;
  return receiptKind(claim.receiptMime, claim.receiptName) !== "other";
}

/** Authenticated receipt endpoint for one claim. */
export function receiptUrl(claimId: string): string {
  return `/api/v1/tenant/expenses/${encodeURIComponent(claimId)}/receipt`;
}

/**
 * Fetches the receipt bytes with the session cookie and wraps them in an
 * object URL. Callers must revoke the returned URL when the viewer unmounts.
 */
export async function fetchReceiptObjectUrl(claimId: string): Promise<{ url: string; kind: ReceiptKind }> {
  const res = await fetch(receiptUrl(claimId), { credentials: "same-origin" });
  if (!res.ok) {
    let message = `Could not load the receipt (${res.status}).`;
    try {
      const json = await res.json();
      if (typeof json?.error === "string") message = json.error;
      else if (json?.error?.message) message = json.error.message;
    } catch {
      // Non-JSON error body: keep the status message.
    }
    throw new Error(message);
  }
  const blob = await res.blob();
  return { url: URL.createObjectURL(blob), kind: receiptKind(blob.type) };
}

/**
 * Client-side pre-check for a picked file: the backend re-validates size and
 * sniffs the real bytes, this only avoids a pointless upload round-trip.
 * Returns a user-facing error or null when the file looks acceptable.
 */
export function validateReceiptFile(
  file: { size: number; type: string; name: string } | null | undefined
): string | null {
  if (!file) return null;
  if (file.size <= 0) return "The selected file is empty.";
  if (file.size > RECEIPT_MAX_BYTES) return "Receipts are limited to 5 MB.";
  if (receiptKind(file.type, file.name) === "other") {
    return "Upload a PDF, PNG, JPEG or WebP receipt.";
  }
  return null;
}

/** Human byte size for the receipt chip. */
export function formatBytes(value: number | null | undefined): string {
  if (value === null || value === undefined || !Number.isFinite(value) || value < 0) return "—";
  if (value < 1024) return `${value} B`;
  if (value < 1024 * 1024) return `${(value / 1024).toFixed(1)} KB`;
  return `${(value / (1024 * 1024)).toFixed(1)} MB`;
}
