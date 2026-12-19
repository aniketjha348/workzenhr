import { describe, expect, test } from "bun:test";
import {
  canSendForSignature,
  expiryBucket,
  expiryBucketLabel,
  isOpenEnvelope,
  nextPendingSigner,
  signatureStatusLabel,
  signatureTone,
} from "./document-lifecycle";
import type { DocumentSignatureSignerDTO } from "../types";

function signer(order: number, status: string): DocumentSignatureSignerDTO {
  return {
    id: `signer-${order}`,
    signerName: `Signer ${order}`,
    signerEmail: `signer${order}@example.com`,
    signerOrder: order,
    status,
    signedAt: null,
  };
}

describe("expiry buckets", () => {
  test("non-overlapping buckets at the boundaries", () => {
    expect(expiryBucket(-1)).toBe("EXPIRED");
    expect(expiryBucket(0)).toBe("DUE_7");
    expect(expiryBucket(7)).toBe("DUE_7");
    expect(expiryBucket(8)).toBe("DUE_30");
    expect(expiryBucket(30)).toBe("DUE_30");
    expect(expiryBucket(31)).toBe("DUE_60");
  });

  test("labels stay human readable", () => {
    expect(expiryBucketLabel("EXPIRED")).toBe("Expired");
    expect(expiryBucketLabel("DUE_30")).toBe("Due in 30 days");
  });
});

describe("signature helpers", () => {
  test("status labels and tones", () => {
    expect(signatureStatusLabel(null)).toBe("Not sent");
    expect(signatureStatusLabel("SENT")).toBe("Sent for signature");
    expect(signatureStatusLabel("SIGNED")).toBe("Signed");
    expect(signatureStatusLabel("SOMETHING_NEW")).toBe("something new");
    expect(signatureTone("SIGNED")).toBe("success");
    expect(signatureTone("SENT")).toBe("warning");
    expect(signatureTone("DECLINED")).toBe("danger");
    expect(signatureTone(null)).toBe("neutral");
  });

  test("next pending signer follows the requested order", () => {
    expect(nextPendingSigner([])).toBeNull();
    expect(nextPendingSigner([signer(1, "SIGNED"), signer(2, "PENDING")])?.signerOrder).toBe(2);
    expect(nextPendingSigner([signer(2, "PENDING"), signer(1, "PENDING")])?.signerOrder).toBe(1);
  });

  test("letters can be sent when issued without an open envelope", () => {
    expect(canSendForSignature("ISSUED")).toBe(true);
    expect(canSendForSignature("ISSUED", "SIGNED")).toBe(false);
    expect(canSendForSignature("ISSUED", "DECLINED")).toBe(true);
    expect(canSendForSignature("ISSUED", "SENT")).toBe(false);
    expect(canSendForSignature("PENDING")).toBe(false);
    expect(isOpenEnvelope("SENT")).toBe(true);
    expect(isOpenEnvelope("SIGNED")).toBe(false);
  });
});
