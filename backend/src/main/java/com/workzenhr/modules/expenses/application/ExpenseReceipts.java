package com.workzenhr.modules.expenses.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;

/**
 * Pure receipt helpers: size/media-type validation and file-name sanitising.
 *
 * <p>The media type is always derived from the magic bytes, never from the
 * client-claimed content type or file extension. Only image/PDF formats that
 * are safe to render inline are accepted (SVG and HTML are deliberately
 * excluded: they execute markup in the viewer's origin).
 */
final class ExpenseReceipts {

    /** Matches the documents module and the servlet multipart cap (5 MB). */
    static final long MAX_BYTES = 5L * 1024 * 1024;

    private static final byte[] PDF = {'%', 'P', 'D', 'F', '-'};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

    private ExpenseReceipts() {
    }

    /** Sniffed media type of an accepted receipt, or null when unsupported. */
    static String sniffMimeType(byte[] content) {
        if (content == null || content.length < 4) {
            return null;
        }
        if (startsWith(content, PDF)) {
            return "application/pdf";
        }
        if (startsWith(content, PNG)) {
            return "image/png";
        }
        if (startsWith(content, JPEG)) {
            return "image/jpeg";
        }
        if (content.length >= 12
                && content[0] == 'R' && content[1] == 'I' && content[2] == 'F' && content[3] == 'F'
                && content[8] == 'W' && content[9] == 'E' && content[10] == 'B' && content[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    /**
     * Validates an upload and returns the sniffed media type.
     * {@code claimedMimeType} is accepted only for documentation purposes and
     * is never trusted.
     */
    static String validate(byte[] content) {
        if (content == null || content.length == 0) {
            throw new BusinessException("Attach a receipt file under the `file` field.");
        }
        if (content.length > MAX_BYTES) {
            throw new BusinessException("Receipts are limited to 5 MB.");
        }
        String mime = sniffMimeType(content);
        if (mime == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Unsupported receipt format. Upload a PDF, PNG, JPEG or WebP file.");
        }
        return mime;
    }

    /** Display name: path/control characters stripped, capped at 200, never blank. */
    static String safeFileName(String fileName) {
        String raw = fileName == null ? "" : fileName;
        int slash = Math.max(raw.lastIndexOf('/'), raw.lastIndexOf('\\'));
        String base = raw.substring(slash + 1).replaceAll("[\\p{Cntrl}]", "").trim();
        if (base.isEmpty()) {
            base = "receipt";
        }
        return base.length() > 200 ? base.substring(0, 200) : base;
    }

    /** Inline-previewable media type (the accepted set is safe to render). */
    static boolean previewable(String mimeType) {
        return "application/pdf".equals(mimeType)
                || "image/png".equals(mimeType)
                || "image/jpeg".equals(mimeType)
                || "image/webp".equals(mimeType);
    }

    private static boolean startsWith(byte[] content, byte[] prefix) {
        if (content.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (content[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }
}
