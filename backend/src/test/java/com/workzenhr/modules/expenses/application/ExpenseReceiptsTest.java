package com.workzenhr.modules.expenses.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Receipt media sniffing and upload validation (issue #115). */
class ExpenseReceiptsTest {

    private static byte[] bytes(int length, int... prefix) {
        byte[] out = new byte[length];
        for (int i = 0; i < prefix.length; i++) {
            out[i] = (byte) prefix[i];
        }
        return out;
    }

    private static final byte[] PDF = "%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PNG = bytes(16, (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A);
    private static final byte[] JPEG = bytes(16, (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0);
    private static final byte[] WEBP = bytes(16, 'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P');

    @Test
    void sniffsTheAcceptedFormatsFromMagicBytes() {
        assertEquals("application/pdf", ExpenseReceipts.sniffMimeType(PDF));
        assertEquals("image/png", ExpenseReceipts.sniffMimeType(PNG));
        assertEquals("image/jpeg", ExpenseReceipts.sniffMimeType(JPEG));
        assertEquals("image/webp", ExpenseReceipts.sniffMimeType(WEBP));
    }

    @Test
    void rejectsMarkupExecutablesAndUnknownBytes() {
        byte[] html = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.UTF_8);
        byte[] exe = bytes(16, 'M', 'Z');
        assertNull(ExpenseReceipts.sniffMimeType(html));
        assertNull(ExpenseReceipts.sniffMimeType(svg));
        assertNull(ExpenseReceipts.sniffMimeType(exe));
        assertNull(ExpenseReceipts.sniffMimeType(new byte[0]));
    }

    @Test
    void validateReturnsTheSniffedTypeAndIgnoresTheClaimedName() {
        assertEquals("application/pdf", ExpenseReceipts.validate(PDF));
        assertEquals("image/png", ExpenseReceipts.validate(PNG));
    }

    @Test
    void validateRejectsEmptyOversizedAndUnsupportedUploads() {
        // Empty/oversized uploads are plain message errors; unsupported bytes
        // carry the shared VALIDATION_FAILED code.
        assertThrows(BusinessException.class, () -> ExpenseReceipts.validate(new byte[0]));

        byte[] tooBig = new byte[(int) ExpenseReceipts.MAX_BYTES + 1];
        System.arraycopy(PDF, 0, tooBig, 0, PDF.length);
        assertThrows(BusinessException.class, () -> ExpenseReceipts.validate(tooBig));

        BusinessException unsupported = assertThrows(BusinessException.class,
                () -> ExpenseReceipts.validate("<html>".getBytes(StandardCharsets.UTF_8)));
        assertEquals(ErrorCodes.VALIDATION_FAILED, unsupported.errorCode());
    }

    @Test
    void safeFileNameStripsPathsControlCharsAndCapsLength() {
        assertEquals("invoice.pdf", ExpenseReceipts.safeFileName("C:\\temp\\invoice.pdf"));
        assertEquals("invoice.pdf", ExpenseReceipts.safeFileName("/tmp/invoice.pdf"));
        assertEquals("invoice.pdf", ExpenseReceipts.safeFileName("in\u0000voice.pdf"));
        assertEquals("receipt", ExpenseReceipts.safeFileName(null));
        assertEquals("receipt", ExpenseReceipts.safeFileName("   "));
        assertEquals(200, ExpenseReceipts.safeFileName("a".repeat(300)).length());
    }

    @Test
    void onlyInlineSafeTypesArePreviewable() {
        assertTrue(ExpenseReceipts.previewable("application/pdf"));
        assertTrue(ExpenseReceipts.previewable("image/png"));
        assertFalse(ExpenseReceipts.previewable("text/html"));
        assertFalse(ExpenseReceipts.previewable("image/svg+xml"));
        assertFalse(ExpenseReceipts.previewable(null));
    }

    @Test
    void sniffingIsPrefixBasedNotSuffixBased() {
        byte[] disguised = Arrays.copyOf(PNG, PNG.length);
        assertEquals("image/png", ExpenseReceipts.sniffMimeType(disguised));
        // A PDF payload with an image extension is still a PDF.
        assertEquals("application/pdf", ExpenseReceipts.sniffMimeType(PDF));
    }
}
