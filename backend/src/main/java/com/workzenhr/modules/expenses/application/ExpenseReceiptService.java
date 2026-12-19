package com.workzenhr.modules.expenses.application;

/**
 * Receipt capture for expense claims (issue #115): the binary lives in object
 * storage under a tenant-prefixed key; the claim row only keeps the key,
 * sniffed media type, size and display name.
 */
public interface ExpenseReceiptService {

    /**
     * Attaches (or replaces) the receipt of one claim. Only the claim owner may
     * upload, and only while the claim can still change (DRAFT, SUBMITTED or
     * REJECTED). The media type is sniffed from the bytes; PDF/PNG/JPEG/WebP up
     * to 5 MB are accepted.
     */
    void attachReceipt(ExpenseActorContext ctx, String claimId, String fileName, byte[] content);

    /**
     * Inline receipt bytes for anyone who may read the claim (owner, read-all
     * holder, or approver on submitted-onwards claims). 404 when no receipt is
     * attached.
     */
    ExpenseReceiptDownload downloadReceipt(ExpenseActorContext ctx, String claimId);
}
