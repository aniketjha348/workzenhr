import { describe, expect, it } from "bun:test";
import {
  canPreviewReceipt,
  formatBytes,
  receiptKind,
  receiptUrl,
  RECEIPT_MAX_BYTES,
  validateReceiptFile,
} from "./receipt";

describe("receiptKind", () => {
  it("classifies the accepted media types", () => {
    expect(receiptKind("application/pdf")).toBe("pdf");
    expect(receiptKind("image/png")).toBe("image");
    expect(receiptKind("image/jpeg")).toBe("image");
    expect(receiptKind("image/webp")).toBe("image");
  });

  it("falls back to the file name when the mime type is missing", () => {
    expect(receiptKind(null, "bill.PDF")).toBe("pdf");
    expect(receiptKind(undefined, "photo.jpg")).toBe("image");
  });

  it("never previews markup or unknown bytes", () => {
    expect(receiptKind("image/svg+xml")).toBe("other");
    expect(receiptKind("text/html")).toBe("other");
    expect(receiptKind(null, "notes.txt")).toBe("other");
  });
});

describe("canPreviewReceipt", () => {
  it("needs an attached, previewable file", () => {
    expect(canPreviewReceipt({ hasReceipt: true, receiptMime: "application/pdf", receiptName: "bill.pdf" })).toBe(true);
    expect(canPreviewReceipt({ hasReceipt: false, receiptMime: "application/pdf", receiptName: "bill.pdf" })).toBe(false);
    expect(canPreviewReceipt({ hasReceipt: true, receiptMime: "text/html", receiptName: "x.html" })).toBe(false);
  });
});

describe("receiptUrl", () => {
  it("builds the authenticated claim receipt path and encodes the id", () => {
    expect(receiptUrl("claim-1")).toBe("/api/v1/tenant/expenses/claim-1/receipt");
    expect(receiptUrl("a/b")).toBe("/api/v1/tenant/expenses/a%2Fb/receipt");
  });
});

describe("validateReceiptFile", () => {
  it("accepts the supported formats within the size cap", () => {
    expect(validateReceiptFile({ size: 1024, type: "application/pdf", name: "bill.pdf" })).toBeNull();
    expect(validateReceiptFile({ size: 1024, type: "image/png", name: "bill.png" })).toBeNull();
    expect(validateReceiptFile(null)).toBeNull();
  });

  it("rejects oversized, empty and unsupported files", () => {
    expect(validateReceiptFile({ size: RECEIPT_MAX_BYTES + 1, type: "application/pdf", name: "bill.pdf" }))
      .toBe("Receipts are limited to 5 MB.");
    expect(validateReceiptFile({ size: 0, type: "application/pdf", name: "bill.pdf" }))
      .toBe("The selected file is empty.");
    expect(validateReceiptFile({ size: 10, type: "text/html", name: "bill.html" }))
      .toBe("Upload a PDF, PNG, JPEG or WebP receipt.");
  });
});

describe("formatBytes", () => {
  it("renders B/KB/MB and degrades on bad input", () => {
    expect(formatBytes(512)).toBe("512 B");
    expect(formatBytes(2048)).toBe("2.0 KB");
    expect(formatBytes(RECEIPT_MAX_BYTES)).toBe("5.0 MB");
    expect(formatBytes(null)).toBe("—");
    expect(formatBytes(-1)).toBe("—");
  });
});
